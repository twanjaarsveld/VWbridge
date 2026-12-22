import socket,threading,subprocess,struct,os,sys
def readn(s,n):
    b=b''
    while len(b)<n:
        v=s.recv(n-len(b))
        if not v: raise EOFError
        b+=v
    return b
def read_packet(s):
    first=readn(s,1)[0]; n=0; mult=1
    while True:
        k=readn(s,1)[0];n+=(k&127)*mult
        if not k&128:break
        mult*=128
    return first,readn(s,n)
def utf(b,i):
    n=int.from_bytes(b[i:i+2],'big'); return b[i+2:i+2+n].decode(),i+2+n
def client(s):
    with s:
        try:
            typ,b=read_packet(s); assert typ==0x10
            name,i=utf(b,0); assert name=='MQTT'
            assert b[i]==4; flags=b[i+1];i+=4
            cid,i=utf(b,i)
            if flags&4:
                will,i=utf(b,i); val,i=utf(b,i)
                assert will=='vwbridge/id4/availability' and val=='offline'
            user,i=utf(b,i);pwd,i=utf(b,i)
            code=5 if user=='denied' else 0 if (user,pwd)==('testbrokeruser','testbrokerpass') else 4
            s.sendall(bytes([0x20,2,0,code]))
            if code:return
            while True:
                typ,b=read_packet(s)
                t=typ>>4
                if t==8:
                    topic,j=utf(b,2);assert topic=='vwbridge/id4/command'
                    s.sendall(bytes([0x90,3])+b[:2]+bytes([1]))
                elif t==3:
                    topic,j=utf(b,0);assert topic=='vwbridge/id4/availability'
                    s.sendall(bytes([0x40,2])+b[j:j+2])
                elif t==12:s.sendall(bytes([0xd0,0]))
                elif t==14:return
        except EOFError:return
        except Exception as e: print("Broker assertion:",type(e).__name__,e,flush=True)
sock=socket.socket();sock.bind(('127.0.0.1',0));sock.listen()
port=sock.getsockname()[1]
def accept():
    while True:
        try: s,_=sock.accept()
        except OSError:return
        threading.Thread(target=client,args=(s,),daemon=True).start()
threading.Thread(target=accept,daemon=True).start()
classpath=sys.argv[1]
r=subprocess.run(['java','-cp',classpath,'nl.twanjaarsveld.vwbridge.MqttSmoke',str(port)],timeout=40)
sock.close()
raise SystemExit(r.returncode)
