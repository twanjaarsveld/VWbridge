package nl.twanjaarsveld.vwbridge;

import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import java.io.IOException;
import java.net.*;
import java.util.UUID;
import javax.net.SocketFactory;
import javax.net.ssl.*;

/** Network-only settings and transport shared by the independent login test and bridge. */
final class MqttSettings {
    final String host, username, password, topic, uri;
    final int port;
    final boolean tls;
    MqttSettings(String host,String port,boolean tls,String username,String password,String topic) {
        String h=host.trim();if(h.startsWith("[")&&h.endsWith("]"))h=h.substring(1,h.length()-1);
        if(h.isEmpty()||h.contains("/")||h.contains("@")||h.contains("?")||h.contains("#")||h.matches(".*\\s.*"))
            throw new IllegalArgumentException("Enter only the broker IP address or hostname.");
        int n;try{n=Integer.parseInt(port.trim());}catch(Exception e){throw new IllegalArgumentException("Port must be a number from 1 to 65535.");}
        if(n<1||n>65535)throw new IllegalArgumentException("Port must be between 1 and 65535.");
        try{
            URI u=new URI(tls?"ssl":"tcp",null,h,n,null,null,null);
            if(u.getHost()==null||u.getPort()!=n)throw new Exception();
            uri=u.toASCIIString();
        }catch(Exception e){throw new IllegalArgumentException("Enter a valid broker IP address or hostname; put the port in its own field.");}
        this.host=h;this.port=n;this.tls=tls;this.username=username.trim();this.password=password;this.topic=topic.trim();
        if(this.username.isEmpty()||this.password.isEmpty())throw new IllegalArgumentException("Enter your MQTT username and password.");
        if(!this.topic.matches("[A-Za-z0-9_-]+(/[A-Za-z0-9_-]+)*")||this.topic.length()>100)throw new IllegalArgumentException("Topic prefix must look like vwbridge/id4.");
    }
    static String clientId(String kind){return "vw"+kind+"-"+UUID.randomUUID().toString().replace("-","").substring(0,14);}
    MqttConnectOptions options(boolean bridge){
        MqttConnectOptions o=new MqttConnectOptions();
        o.setMqttVersion(MqttConnectOptions.MQTT_VERSION_3_1_1);
        o.setUserName(username);o.setPassword(password.toCharArray());
        o.setCleanSession(true);o.setAutomaticReconnect(false);o.setConnectionTimeout(10);o.setKeepAliveInterval(30);
        o.setMaxInflight(40); // Startup telemetry can exceed Paho's default 10; discovery is also serialized.
        if(tls){o.setSocketFactory(SSLSocketFactory.getDefault());o.setHttpsHostnameVerificationEnabled(true);}
        else o.setSocketFactory(new LocalSocketFactory());
        if(bridge)o.setWill(topic+"/availability","offline".getBytes(java.nio.charset.StandardCharsets.UTF_8),1,true);
        return o;
    }
    static boolean privateAddress(InetAddress a){
        if(a==null||a.isAnyLocalAddress()||a.isMulticastAddress())return false;
        if(a.isLoopbackAddress()||a.isSiteLocalAddress()||a.isLinkLocalAddress())return true;
        byte[] b=a.getAddress();
        return b.length==16&&(b[0]&0xfe)==0xfc || b.length==4&&(b[0]&0xff)==100&&(b[1]&0xc0)==0x40; // ULA/Tailscale/CGNAT
    }
    /** For non-TLS connections require the actual resolved socket peer to be a local/private address. */
    static final class NonLocalAddressException extends IOException {
        NonLocalAddressException(){super("Unencrypted MQTT is restricted to local/private addresses.");}
    }
    static final class LocalSocket extends Socket {
        @Override public void connect(SocketAddress endpoint,int timeout)throws IOException{
            if(!(endpoint instanceof InetSocketAddress))throw new NonLocalAddressException();
            InetSocketAddress a=(InetSocketAddress)endpoint;
            if(a.isUnresolved())throw new UnknownHostException(a.getHostString());
            if(!privateAddress(a.getAddress()))throw new NonLocalAddressException();
            super.connect(endpoint,timeout);
        }
        @Override public void connect(SocketAddress endpoint)throws IOException{connect(endpoint,0);}
    }
    static final class LocalSocketFactory extends SocketFactory {
        @Override public Socket createSocket(){return new LocalSocket();}
        @Override public Socket createSocket(String host,int port)throws IOException{return createSocket(new InetSocketAddress(host,port),null);}
        @Override public Socket createSocket(InetAddress host,int port)throws IOException{return createSocket(new InetSocketAddress(host,port),null);}
        @Override public Socket createSocket(String host,int port,InetAddress local,int localPort)throws IOException{return createSocket(new InetSocketAddress(host,port),new InetSocketAddress(local,localPort));}
        @Override public Socket createSocket(InetAddress host,int port,InetAddress local,int localPort)throws IOException{return createSocket(new InetSocketAddress(host,port),new InetSocketAddress(local,localPort));}
        private Socket createSocket(InetSocketAddress remote,InetSocketAddress local)throws IOException{
            Socket socket=new LocalSocket();try{if(local!=null)socket.bind(local);socket.connect(remote,10000);return socket;}catch(IOException e){try{socket.close();}catch(Exception ignored){}throw e;}
        }
    }
    static final long INITIAL_RETRY_MS=2000, MAX_RETRY_MS=30000, HEALTHY_MS=60000;
    static long nextRetryDelay(long delay){return Math.min(MAX_RETRY_MS,Math.max(INITIAL_RETRY_MS,delay)*2);}
    static boolean permanentFailure(Throwable e){
        for(Throwable q=e;q!=null;q=q.getCause()){
            if(q instanceof NonLocalAddressException||q instanceof IllegalArgumentException||q instanceof LinkageError
                ||q instanceof SSLHandshakeException||q instanceof SSLPeerUnverifiedException||q instanceof java.security.cert.CertificateException)return true;
            if(q instanceof MqttException){
                int code=((MqttException)q).getReasonCode();
                if(code==1||code==2||code==4||code==5||code==128)return true;
            }
        }
        return false;
    }
    // Paho wraps TCP errors in MQTT 32109. Print only a bounded safe cause class,
    // never a broker address, credential or arbitrary exception message.
    static String transportCause(Throwable e){
        Throwable q=e==null?null:e.getCause();
        while(q!=null){
            if(q instanceof java.io.EOFException)return " (peer closed stream)";
            if(q instanceof SocketTimeoutException)return " (socket timeout)";
            if(q instanceof SocketException)return " (socket disconnected)";
            if(q instanceof IOException)return " ("+q.getClass().getSimpleName()+")";
            q=q.getCause();
        }
        return "";
    }
    static String failure(Throwable e) {
        for(Throwable q=e;q!=null;q=q.getCause()){
            if(q instanceof NonLocalAddressException)return "TLS is required for public brokers. Use TLS or your broker's local IP.";
            if(q instanceof UnknownHostException)return "Broker address not found. Check the IP/hostname and Wi-Fi.";
            if(q instanceof SSLHandshakeException||q instanceof SSLPeerUnverifiedException||q instanceof java.security.cert.CertificateException)
                return "TLS certificate or hostname verification failed. Use a matching hostname and trusted certificate.";
            if(q instanceof SSLException)return "TLS negotiation failed. Check whether the broker/port expects TLS.";
            if(q instanceof ConnectException)return "Connection refused or unreachable. Check broker IP, port and whether Mosquitto is running.";
            if(q instanceof NoRouteToHostException)return "No route to broker. Connect to the correct Wi-Fi or VPN.";
            if(q instanceof SocketTimeoutException)return "Connection timed out. Check Wi-Fi, firewall, port and TLS setting.";
            if(q instanceof java.io.EOFException)return "Broker closed the connection. Check its MQTT port, TLS and authentication.";
            if(q instanceof MqttException){
                int code=((MqttException)q).getReasonCode();
                switch(code){
                    case 1:return "Broker rejected MQTT 3.1.1 protocol (code 1).";
                    case 2:return "Broker rejected the client ID (code 2).";
                    case 3:return "Broker unavailable (code 3).";
                    case 4:return "MQTT login rejected: incorrect username or password (code 4).";
                    case 5:return "MQTT login not authorized (code 5). Check broker account and access permissions.";
                    case 128:return "Broker denied subscription. Check MQTT topic permissions.";
                    case 32000:return "MQTT connection timed out. Check IP, port, firewall and TLS.";
                    case 32109:return "MQTT connection lost (code 32109)"+transportCause(q)+". Check Wi-Fi and broker availability.";
                    case 32202:return "MQTT publish window full (code 32202); retrying discovery after acknowledgements.";
                    default:break;
                }
            }
        }
        if(e instanceof IllegalArgumentException)return "Invalid MQTT settings. Check the broker address, port and login fields.";
        if(e instanceof LinkageError)return "MQTT library could not start on this Android version.";
        if(e instanceof MqttException)return "MQTT connection failed (code "+((MqttException)e).getReasonCode()+"). Check port, TLS and broker logs.";
        return "MQTT failed ("+e.getClass().getSimpleName()+"). Check broker settings and network.";
    }
    /** No accessibility permission, subscription, publishing or vehicle action required. */
    String testLogin(){
        MqttAsyncClient c=null;try{
            c=new MqttAsyncClient(uri,clientId("test"),new MemoryPersistence());
            c.connect(options(false)).waitForCompletion(15000);
            if(!c.isConnected())return "Login test did not establish a connection.";
            return "Login successful. Broker accepted your credentials.";
        }catch(Exception|LinkageError e){return failure(e);}
        finally{
            if(c!=null){try{if(c.isConnected())c.disconnect().waitForCompletion(1200);}catch(Exception ignored){}
                try{c.close(true);}catch(Exception ignored){}}
        }
    }
}
