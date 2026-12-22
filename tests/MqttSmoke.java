package nl.twanjaarsveld.vwbridge;
import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import java.net.*;
public class MqttSmoke {
    static void require(boolean value,String detail){if(!value)throw new AssertionError(detail);System.out.println("PASS: "+detail);}
    public static void main(String[] args)throws Exception{
        require(!MqttSettings.permanentFailure(new java.net.SocketTimeoutException("temporary")),"setup timeout remains retryable");
        MqttException lost=new MqttException(32109,new java.io.EOFException("test"));
        require(!MqttSettings.permanentFailure(lost)&&MqttSettings.failure(lost).contains("peer closed stream"),"temporary connection loss reports safe underlying cause and retries");
        require(MqttSettings.permanentFailure(new MqttException(4))&&MqttSettings.permanentFailure(new MqttException(5))&&MqttSettings.permanentFailure(new MqttException(128)),"explicit auth and ACL errors require user correction");
        require(MqttSettings.nextRetryDelay(2000)==4000&&MqttSettings.nextRetryDelay(16000)==30000&&MqttSettings.nextRetryDelay(30000)==30000,"reconnect backoff is capped");
        String port=args[0];
        MqttSettings good=new MqttSettings("127.0.0.1",port,false,"testbrokeruser","testbrokerpass","vwbridge/id4");
        require(good.options(true).getMaxInflight()==40,"startup publish window accommodates sensor and discovery updates");
        require(good.uri.equals("tcp://127.0.0.1:"+port),"custom numeric port forms correct local broker URI");
        String ok=good.testLogin();System.out.println(ok);require(ok.startsWith("Login successful"),"real MQTT CONNECT / CONNACK login succeeds");
        String wrong=new MqttSettings("127.0.0.1",port,false,"testbrokeruser","wrong","vwbridge/id4").testLogin();System.out.println(wrong);require(wrong.contains("code 4"),"wrong credentials reported");
        String denied=new MqttSettings("127.0.0.1",port,false,"denied","testbrokerpass","vwbridge/id4").testLogin();System.out.println(denied);require(denied.contains("code 5"),"unauthorized credentials reported");
        MqttAsyncClient c=new MqttAsyncClient(good.uri,MqttSettings.clientId("bridge"),new MemoryPersistence());
        try{
            c.connect(good.options(true)).waitForCompletion(12000);
            IMqttToken sub=c.subscribe("vwbridge/id4/command",1);sub.waitForCompletion(4000);
            require(sub.getGrantedQos()[0]==1,"command topic subscription succeeds");
            c.publish("vwbridge/id4/availability","online".getBytes("UTF-8"),1,true).waitForCompletion(4000);
            require(c.isConnected(),"availability QoS 1 publication acknowledged");
            c.disconnect().waitForCompletion(3000);
        }finally{c.close(true);}
        require(new MqttSettings("example.org","8883",true,"u","p","vwbridge/id4").uri.equals("ssl://example.org:8883"),"TLS settings form correct URI");
        try{new MqttSettings("127.0.0.1","70000",false,"u","p","vwbridge/id4");throw new AssertionError("invalid port accepted");}catch(IllegalArgumentException expected){System.out.println("PASS: invalid port rejected");}
        try{new MqttSettings("ssl://example.org","8883",true,"u","p","vwbridge/id4");throw new AssertionError("scheme accepted");}catch(IllegalArgumentException expected){System.out.println("PASS: URL prefix rejected");}
        try{new MqttSettings.LocalSocket().connect(new InetSocketAddress(InetAddress.getByAddress(new byte[]{8,8,8,8}),1883),50);throw new AssertionError("public plaintext allowed");}catch(MqttSettings.NonLocalAddressException expected){System.out.println("PASS: public plaintext socket blocked without transmitting credentials");}
    }
}
