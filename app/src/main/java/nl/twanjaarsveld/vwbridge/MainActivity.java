package nl.twanjaarsveld.vwbridge;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.JSONArray;

public class MainActivity extends Activity {
    private static final int INK=0xff143342, TEAL=0xff087e80, MUTED=0xff526975, BG=0xfff3f6f7;
    Store store; LinearLayout body; TextView status, log, vehicleValues, quickState, chargingValues, locationValues, phoneVoltage, screenModeStatus; final java.util.EnumMap<RefreshKind,RefreshUi> refreshUis=new java.util.EnumMap<>(RefreshKind.class); TextView[] recipeStates=new TextView[Store.COMMANDS.length];
    EditText broker,port,user,password,topic,haRoot; CheckBox tls,foreground,haDiscovery; TextView mqttStatus,testResult,haStatus; Button testButton; String confirmedPlain=""; boolean testing=false;
    Handler h=new Handler(Looper.getMainLooper());
    final Runnable refresh=new Runnable(){public void run(){update();h.postDelayed(this,800);}};
    int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    TextView txt(String text,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(text);t.setTextColor(color);t.setTextSize(size);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;
    }
    void add(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    void space(LinearLayout l,int n){View v=new View(this);l.addView(v,new LinearLayout.LayoutParams(1,dp(n)));}
    GradientDrawable rounded(int c,int r){GradientDrawable d=new GradientDrawable();d.setColor(c);d.setCornerRadius(dp(r));return d;}
    LinearLayout card(String title){LinearLayout c=new LinearLayout(this);c.setOrientation(1);c.setPadding(dp(16),dp(15),dp(16),dp(17));c.setBackground(rounded(Color.WHITE,16));add(body,c);add(c,txt(title,20,INK,true));space(c,8);return c;}
    Button button(String text,boolean primary,Runnable task){Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setTextSize(15);b.setTextColor(primary?Color.WHITE:TEAL);b.setBackground(rounded(primary?TEAL:0xffe6f4f3,10));b.setMinHeight(dp(48));b.setPadding(dp(12),dp(8),dp(12),dp(8));b.setOnClickListener(v->task.run());return b;}
    void full(LinearLayout l,String text,boolean primary,Runnable r){add(l,button(text,primary,r));space(l,8);}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    BridgeService service(){BridgeService s=BridgeService.instance;if(s==null)toast("First enable VW Bridge in Android Accessibility settings.");return s;}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);store=new Store(this);
        if(Build.VERSION.SDK_INT>=35) getWindow().getDecorView().setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets in=i.getInsets(WindowInsets.Type.systemBars());v.setPadding(in.left,in.top,in.right,in.bottom);return i;});
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(BG);
        body=new LinearLayout(this);body.setOrientation(1);body.setPadding(dp(18),dp(18),dp(18),dp(28));scroll.addView(body);setContentView(scroll);
        add(body,txt("VW Bridge",32,INK,true));add(body,txt("Personal vehicle automation  ·  v0.6.22",14,MUTED,false));space(body,18);
        LinearLayout c=card("Connection");
        status=txt("",15,INK,true);add(c,status);space(c,8);
        add(c,txt("Enable Accessibility once. The bridge inspects Volkswagen and its location share sheet. Optional dedicated phone mode can wake a non-secure phone.",14,MUTED,false));space(c,12);
        full(c,"Open Accessibility settings",true,()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        full(c,"Open Volkswagen app",false,()->openVW());
        space(body,12);
        c=card("Dedicated bridge phone");
        CheckBox screenMode=check(c,"Wake and lock screen automatically",store.bool(BridgeScreenMode.PREF,false));
        screenModeStatus=txt("",14,MUTED,false);add(c,screenModeStatus);space(c,6);
        add(c,txt("For Android 9+ with no PIN, password or pattern. Opens VW for remote commands and enabled automatic refreshes, then locks the screen if Bridge woke it. The CPU can stay awake for MQTT and timers; keep the phone powered.",13,MUTED,false));space(c,8);
        screenMode.setOnCheckedChangeListener((v,checked)->{
            if(checked&&!BridgeScreenMode.supported(this)){screenMode.setChecked(false);toast("Requires a phone without a secure screen lock (Android 9+).");return;}
            store.p.edit().putBoolean(BridgeScreenMode.PREF,checked).apply();
            BridgeService svc=BridgeService.instance;
            if(svc!=null&&svc.screenMode!=null){if(!checked)svc.screenMode.end(false);svc.screenMode.updateCpu();}
            update();
        });
        phoneVoltage=txt("Phone battery voltage: Not read yet",16,INK,true);add(c,phoneVoltage);
        space(body,12);
        c=card("Volkswagen controls");
        quickState=txt("",16,INK,true);add(c,quickState);space(c,8);
        CheckBox preset=check(c,"Use built-in VW climate layout (EN/NL)",store.bool("vw_preset",true));
        preset.setOnCheckedChangeListener((v,checked)->store.p.edit().putBoolean("vw_preset",checked).apply());
        add(c,txt("Start from the VW vehicle dashboard. Built-in climate controls open the Air Conditioning tile and check the panel before clicking Start or Stop. Disable the preset to use your saved climate routines.",13,MUTED,false));space(c,8);
        full(c,"Start climate",true,()->runQuick("climate_start",-1));
        full(c,"Stop climate",false,()->runQuick("climate_stop",-1));
        full(c,"Refresh climate status",false,()->runQuick("climate_read",-1));
        full(c,"Set climate temperature",true,()->setClimateTemperature());
        addRefreshControls(c,RefreshKind.CLIMATE);
        space(c,6);
        space(c,6);add(c,txt("Charging limit",17,INK,true));space(c,4);
        Spinner limit=new Spinner(this);String[] choices={"50%","60%","70%","80%","90%","100%"};
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,choices);limit.setAdapter(adapter);
        int priorLimit=store.reading("charge_limit_percent").optInt("value",80);limit.setSelection(Math.max(0,Math.min(5,(priorLimit-50)/10)));add(c,limit);
        full(c,"Set charging limit",true,()->runQuick("charge_limit",50+limit.getSelectedItemPosition()*10));
        full(c,"Read charging limit",false,()->runQuick("charge_limit_read",-1));
        add(c,txt("The bridge adjusts the limit, presses Save and verifies the stored value. The setting does not affect location-specific charge limits. No MQTT needed for these tests.",13,MUTED,false));
        space(body,12);
        c=card("Charging");
        chargingValues=txt("",16,INK,true);add(c,chargingValues);space(c,8);
        CheckBox chargingPreset=check(c,"Use built-in VW charging controls",store.bool("vw_charging_preset",true));
        chargingPreset.setOnCheckedChangeListener((v,checked)->store.p.edit().putBoolean("vw_charging_preset",checked).apply());
        full(c,"Start charging",true,()->runQuick("charging_start",-1));
        full(c,"Stop charging",false,()->runQuick("charging_stop",-1));
        full(c,"Refresh charging data",false,()->runQuick("charging_read",-1));
        add(c,txt("Refresh charging data only reads the Volkswagen charging popup.",13,MUTED,false));
        space(c,12);
        addRefreshControls(c,RefreshKind.BATTERY);
        add(c,txt("Battery refresh includes range and charging details.",13,MUTED,false));
        space(body,12);
        c=card("Vehicle data");
        vehicleValues=txt("",17,INK,true);add(c,vehicleValues);space(c,8);
        full(c,"Refresh battery / range",true,()->runQuick("battery_range_read",-1));
        add(c,txt("Battery and range are read from the Volkswagen dashboard or battery details. If the vehicle is not synchronized, these can be old values. MQTT retains the last reading.",14,MUTED,false));
        space(body,12);
        c=card("Vehicle location");
        locationValues=txt("",15,INK,true);add(c,locationValues);space(c,8);
        add(c,txt("Automatically opens Map, identifies the vehicle and selects VW Bridge in Share. Screen recognition stays on your phone. Enable screenshot capability by turning Accessibility off and on after updating. Location sync pauses while locked unless dedicated bridge mode is enabled.",14,MUTED,false));space(c,8);
        full(c,"Refresh vehicle location now",true,()->runQuick("location_read",-1));
        addRefreshControls(c,RefreshKind.LOCATION);
        add(c,txt("Manual fallback: Map → car → Share → VW Bridge.",13,MUTED,false));
        full(c,"Open Volkswagen app to share",false,()->openVW());
        full(c,"Paste vehicle location link",false,()->startActivity(new Intent(this,LocationShareActivity.class)));
        space(body,12);
        c=card("Offline test mode");
        add(c,txt("No MQTT needed. Record up to 40 steps. Start on your home vehicle screen, open Climate, then tap Start. Check the step counter after each tap. If a tap is missed, use Tap select or Pick list. Steps lets you review, add waits and Back. Save, then run from the same starting screen.",14,MUTED,false));space(c,12);
        full(c,"Inspect Volkswagen controls",true,()->{BridgeService s=service();if(s!=null)s.beginTeach(null);});
        for(int i=0;i<Store.COMMANDS.length;i++){
            final String cmd=Store.COMMANDS[i];
            space(c,8);add(c,txt(Store.LABELS[i],16,INK,true));recipeStates[i]=txt("",13,MUTED,false);add(c,recipeStates[i]);recipeStates[i].setOnClickListener(v->review(cmd));space(c,6);
            LinearLayout row=new LinearLayout(this);row.setOrientation(0);add(c,row);
            Button teach=button("Record",false,()->{
                BridgeService s=service();if(s!=null)new AlertDialog.Builder(this).setTitle("Record "+Store.label(cmd)).setMessage("vehicle_data".equals(cmd)?"Start on the usual VW home screen. Record navigation only. When the battery or range is visible, choose Data and select that exact number. Repeat on other screens, optionally record waits or Back. Save. The selected values are published immediately if MQTT is connected.":"Start from the usual VW home screen. Tap every required button in sequence, e.g. Climate then Start. Check that each increases the counter; otherwise use Tap select or Pick list. These are real vehicle actions. Save the finished routine.").setNegativeButton("Cancel",null).setPositiveButton("Start recording",(d,w)->s.beginTeach(cmd)).show();
            });
            Button run=button("Run test",true,()->{
                BridgeService s=service();if(s==null)return;if(!store.available(cmd)){toast("Record this routine first.");return;}
                new AlertDialog.Builder(this).setTitle("Run "+Store.label(cmd)+"?").setMessage("vehicle_data".equals(cmd)?"The VW app will read the dashboard/battery details automatically or navigate your saved read-only routine. No charging or climate actions.":"The real Volkswagen app will open. Start from the vehicle dashboard for built-in controls, or from the same screen used for recording. Controls will be clicked once; check the displayed response.").setNegativeButton("Cancel",null).setPositiveButton("Run",(d,w)->s.local(cmd)).show();
            });
            Button delete=button("Clear",false,()->new AlertDialog.Builder(this).setTitle("Clear saved routine?").setNegativeButton("Cancel",null).setPositiveButton("Clear",(d,w)->{store.remove(cmd);update();}).show());
            row.addView(teach,new LinearLayout.LayoutParams(0,dp(48),1));LinearLayout.LayoutParams spacing=new LinearLayout.LayoutParams(0,dp(48),1);spacing.leftMargin=dp(6);row.addView(run,spacing);LinearLayout.LayoutParams last=new LinearLayout.LayoutParams(0,dp(48),.8f);last.leftMargin=dp(6);row.addView(delete,last);
        }
        space(body,12);c=card("MQTT connection");
        add(c,txt("Enter the details of your own MQTT broker. Test the login first, then connect to enable remote commands.",14,MUTED,false));space(c,8);
        mqttStatus=txt("",15,INK,true);add(c,mqttStatus);space(c,8);
        String oldUri=store.get("broker","");String initialHost="";String initialPort="1883";boolean initialTls=false;
        try{java.net.URI prior=new java.net.URI(oldUri);if(prior.getHost()!=null){initialHost=prior.getHost();initialTls="ssl".equals(prior.getScheme());initialPort=prior.getPort()>0?String.valueOf(prior.getPort()):initialTls?"8883":"1883";}}catch(Exception ignored){}
        broker=field(c,"Broker IP address / hostname",initialHost,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        broker.setHint("192.168.1.100");
        port=field(c,"Port",initialPort,InputType.TYPE_CLASS_NUMBER);
        port.setHint("1883");
        user=field(c,"Username",store.get("username",""),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        password=field(c,"MQTT password","",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setHint(store.get("secret","").isEmpty()?"Enter password":"Saved password (leave blank to keep)");
        tls=check(c,"Use TLS encryption (SSL)",initialTls);
        add(c,txt("For a trusted local Mosquitto broker: usually port 1883, TLS off. For an encrypted broker: usually port 8883, TLS on. Enter no tcp:// or ssl:// prefix.",13,MUTED,false));
        tls.setOnCheckedChangeListener((v,checked)->{
            String n=port.getText().toString().trim();
            if(n.isEmpty()||checked&&n.equals("1883")||!checked&&n.equals("8883"))port.setText(checked?"8883":"1883");
        });
        space(c,10);
        testButton=button("Test login",false,()->testMqtt());add(c,testButton);space(c,6);
        testResult=txt("No login test yet. A login test does not register a device.",14,MUTED,false);add(c,testResult);space(c,10);
        topic=field(c,"Topic prefix (optional)",store.get("topic","vwbridge/id4"),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        haDiscovery=check(c,"Home Assistant automatic device discovery",store.bool("ha_discovery",true));
        haRoot=field(c,"Discovery prefix",store.get("ha_root","homeassistant"),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        haStatus=txt("",14,MUTED,false);add(c,haStatus);space(c,6);
        full(c,"Publish Home Assistant device",false,()->{BridgeService s=BridgeService.instance;if(s==null||s.mqtt==null||!s.mqtt.ready){toast("Use Save & connect and wait for MQTT connected first.");return;}if(!store.bool("ha_discovery",true)){toast("Enable Home Assistant discovery and save first.");return;}s.mqtt.publishDiscovery(true);update();});
        add(c,txt("After connecting, VW Bridge appears under Home Assistant → MQTT → Devices. Battery, Range and last read timestamp appear as sensors. Climate and charging limit stay available while a command runs. Bridge busy and Ready for commands show execution status separately; dedicated phone mode can wake an unlocked-by-swipe phone automatically. Battery and climate automatic refresh switches and minute sliders also appear in HA. Numeric sensor states use whole numbers. If HA still adds decimals, set Display precision to 0 in that entity’s settings.",13,MUTED,false));
        foreground=check(c,"Allow remote commands to open Volkswagen over other apps",store.bool("foreground",false));
        add(c,txt("Connect enables remote commands for taught routines. With foreground launch off, queued commands wait for Volkswagen to be open unless dedicated bridge mode is enabled. Secure lock screens are never dismissed.",13,MUTED,false));space(c,10);
        full(c,"Save & connect",true,()->save());
        full(c,"Disconnect MQTT",false,()->{store.p.edit().putBoolean("remote",false).apply();BridgeService s=BridgeService.instance;if(s!=null)s.configureMqtt();update();toast("MQTT disconnected");});
        add(c,txt("Commands: "+store.get("topic","vwbridge/id4")+"/command",13,MUTED,false));
        space(body,12);c=card("Activity log");log=txt("",13,MUTED,false);log.setTextIsSelectable(true);add(c,log);space(c,8);
        full(c,"Copy log",false,()->{android.content.ClipboardManager cm=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);cm.setPrimaryClip(ClipData.newPlainText("VW Bridge log",store.get("log","")));toast("Copied");});
        full(c,"Clear log",false,()->{store.p.edit().remove("log").apply();update();});
        update();
    }
    void addRefreshControls(LinearLayout card,RefreshKind kind){
        RefreshUi ui=new RefreshUi(card,kind);refreshUis.put(kind,ui);
    }
    final class RefreshUi {
        final RefreshKind kind; final CheckBox enabled,launch;final SeekBar interval;final TextView intervalLabel,state;
        boolean syncing,dragging;
        RefreshUi(LinearLayout c,RefreshKind k){
            kind=k;space(c,8);
            enabled=check(c,k.label+" automatic refresh",store.refreshEnabled(k));
            intervalLabel=txt(ChargingRefreshSchedule.label(store.refreshMinutes(k)),15,INK,true);add(c,intervalLabel);
            interval=new SeekBar(MainActivity.this);interval.setMax(60);interval.setMin(1);interval.setProgress(store.refreshMinutes(k));
            interval.setContentDescription(k.label+" refresh interval in minutes");
            interval.setProgressTintList(android.content.res.ColorStateList.valueOf(TEAL));interval.setThumbTintList(android.content.res.ColorStateList.valueOf(TEAL));add(c,interval);
            LinearLayout endpoints=new LinearLayout(MainActivity.this);endpoints.setOrientation(LinearLayout.HORIZONTAL);add(c,endpoints);
            TextView min=txt("1 min",12,MUTED,false),max=txt("60 min",12,MUTED,false);max.setGravity(Gravity.END);
            endpoints.addView(min,new LinearLayout.LayoutParams(0,-2,1));endpoints.addView(max,new LinearLayout.LayoutParams(0,-2,1));
            launch=check(c,"Open Volkswagen automatically for "+k.label.toLowerCase(java.util.Locale.ROOT)+" refresh",store.bool(k.launchPref(),false));
            state=txt("",13,MUTED,false);add(c,state);
            add(c,txt("Also configurable in Home Assistant. Reads pause while busy or locked unless dedicated bridge mode is enabled. Automatic checks may switch between known VW popups; opening VW over other apps requires the local toggle above or dedicated bridge mode.",13,MUTED,false));
            enabled.setOnCheckedChangeListener((v,checked)->{if(!syncing){store.p.edit().putBoolean(k.enabledPref(),checked).apply();update(BridgeService.instance);}});
            launch.setOnCheckedChangeListener((v,checked)->{if(!syncing)store.p.edit().putBoolean(k.launchPref(),checked).apply();});
            interval.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar bar,int progress,boolean fromUser){
                    intervalLabel.setText(ChargingRefreshSchedule.label(progress));
                    if(fromUser)store.p.edit().putInt(k.minutesPref(),progress).apply();
                }
                public void onStartTrackingTouch(SeekBar bar){dragging=true;}
                public void onStopTrackingTouch(SeekBar bar){dragging=false;update(BridgeService.instance);}
            });
            update(BridgeService.instance);
        }
        void update(BridgeService service){
            syncing=true;
            try{
                boolean on=store.refreshEnabled(kind);enabled.setChecked(on);launch.setChecked(store.bool(kind.launchPref(),false));launch.setEnabled(on);
                // Interval can be set before enabling, including via HA.
                if(!dragging){int minutes=store.refreshMinutes(kind);interval.setProgress(minutes);intervalLabel.setText(ChargingRefreshSchedule.label(minutes));}
                state.setText(service!=null?service.refreshStatus(kind):on?"Enable Accessibility to sync":"Automatic refresh off");
            }finally{syncing=false;}
        }
    }
    void setClimateTemperature(){
        BridgeService s=service();if(s==null)return;
        if(!store.tempSupported()){toast("Enable the built-in Volkswagen layout first.");return;}
        int min=(int)Math.round(store.tempMin()*2),max=(int)Math.round(store.tempMax()*2);
        String[] options=new String[max-min+1];
        for(int i=0;i<options.length;i++)options[i]=VehicleTelemetry.format((min+i)/2.0)+" °C";
        double prior=store.reading("climate_target_c").optDouble("value",20);
        final int[] choice={Math.max(0,Math.min(options.length-1,(int)Math.round(prior*2)-min))};
        new AlertDialog.Builder(this).setTitle("Climate target temperature")
            .setSingleChoiceItems(options,choice[0],(d,i)->choice[0]=i)
            .setNegativeButton("Cancel",null).setPositiveButton("Set",(d,w)->s.local("climate_temperature",-1,(min+choice[0])/2.0)).show();
    }
    void runQuick(String cmd,int limit){
        BridgeService s=service();if(s==null)return;
        if(!store.available(cmd)){toast("Enable the built-in layout or record a routine first.");return;}
        String question="charge_limit".equals(cmd)?"Set Volkswagen charging limit to "+limit+"%?":Store.label(cmd)+"?";
        new AlertDialog.Builder(this).setTitle(question).setMessage("Opens the real VW app. The phone must stay unlocked. Use the vehicle dashboard as the starting screen. Close any unsaved Settings edits first.").setNegativeButton("Cancel",null).setPositiveButton("Run",(d,w)->{if("location_read".equals(cmd)&&android.os.Build.VERSION.SDK_INT>=30)startActivity(new Intent(this,TouchCalibrationActivity.class));else s.local(cmd,limit);}).show();
    }
    private void openVW(){Intent i=getPackageManager().getLaunchIntentForPackage(Store.VW);if(i==null)toast("Install the official EU Volkswagen app first.");else startActivity(i);}
    EditText field(LinearLayout c,String label,String initial,int type){space(c,8);add(c,txt(label,13,INK,true));EditText e=new EditText(this);e.setSingleLine(true);e.setInputType(type);e.setText(initial);e.setTextSize(15);add(c,e);return e;}
    CheckBox check(LinearLayout c,String label,boolean checked){CheckBox x=new CheckBox(this);x.setText(label);x.setTextColor(INK);x.setTextSize(14);x.setChecked(checked);add(c,x);return x;}
    MqttSettings readMqtt(){
        String entered=password.getText().toString();String hostname=broker.getText().toString();
        String username=user.getText().toString().trim();String topicValue=topic.getText().toString().trim();
        if(topicValue.isEmpty())topicValue="vwbridge/id4";
        try{
            if(entered.isEmpty()&&!store.get("secret","").isEmpty()){
                java.net.URI old=new java.net.URI(store.get("broker",""));
                String previous=old.getHost()==null?"":old.getHost().replace("[","").replace("]","");
                String now=hostname.trim().replace("[","").replace("]","");
                if(!previous.equalsIgnoreCase(now)||!username.equals(store.get("username","")))throw new IllegalArgumentException("Enter the password again when changing the broker or username.");
                entered=store.password();
            }
            return new MqttSettings(hostname,port.getText().toString(),tls.isChecked(),username,entered,topicValue);
        }catch(IllegalArgumentException e){toast(e.getMessage());testResult.setText(e.getMessage());}
        catch(Exception e){toast("Saved password could not be opened. Enter it again.");testResult.setText("Enter your MQTT password again.");}
        return null;
    }
    void approveTransport(MqttSettings settings,Runnable task){
        if(settings.tls||confirmedPlain.equals(settings.uri)){task.run();return;}
        new AlertDialog.Builder(this).setTitle("Unencrypted MQTT")
            .setMessage("TLS is off. Your MQTT username and password will travel unencrypted. Continue only on a trusted local network or VPN. Public broker addresses require TLS.")
            .setNegativeButton("Cancel",null).setPositiveButton("Use local broker",(d,w)->{confirmedPlain=settings.uri;task.run();}).show();
    }
    void testMqtt(){
        if(testing)return;MqttSettings settings=readMqtt();if(settings==null)return;
        approveTransport(settings,()->{
            testing=true;testButton.setEnabled(false);testResult.setTextColor(MUTED);testResult.setText("Testing login at "+settings.host+":"+settings.port+"…");
            new Thread(()->{
                String message=settings.testLogin();h.post(()->{if(isFinishing()||isDestroyed())return;testing=false;testButton.setEnabled(true);testResult.setText(message);testResult.setTextColor(message.startsWith("Login successful")?TEAL:0xffa73127);store.log("MQTT test: "+message);});
            },"VW-MQTT-test").start();
        });
    }
    void save(){
        MqttSettings settings=readMqtt();if(settings==null)return;
        String discoveryRoot=haRoot.getText().toString().trim();
        if(haDiscovery.isChecked()&&!HomeAssistantDiscovery.validRoot(discoveryRoot)){toast("Enter a valid discovery prefix, usually homeassistant.");return;}
        approveTransport(settings,()->{
            try{if(password.length()>0)store.savePassword(settings.password);}catch(Exception e){toast("Android Keystore could not save the broker password.");return;}
            store.p.edit().putString("broker",settings.uri).putString("username",settings.username).putString("topic",settings.topic).putBoolean("plain",!settings.tls).putBoolean("foreground",foreground.isChecked()).putBoolean("remote",true).putBoolean("ha_discovery",haDiscovery.isChecked()).putString("ha_root",HomeAssistantDiscovery.validRoot(discoveryRoot)?discoveryRoot:"homeassistant").apply();
            password.setText("");password.setHint("Saved password (leave blank to keep)");
            BridgeService s=BridgeService.instance;
            if(s!=null)s.configureMqtt();else toast("Credentials saved. Enable Accessibility to keep MQTT connected. Test login works without it.");
            update();
        });
    }
    void review(String cmd){
        org.json.JSONArray a=store.recipe(cmd);if(a.length()==0){toast("No steps recorded yet.");return;}
        StringBuilder text=new StringBuilder();
        for(int i=0;i<a.length();i++){org.json.JSONObject step=a.optJSONObject(i);if(step!=null)text.append(i+1).append(". ").append(VehicleTelemetry.stepName(step)).append("\n");}
        new AlertDialog.Builder(this).setTitle(Store.label(cmd)+" · saved steps").setMessage(text.toString()).setPositiveButton("Close",null).show();
    }
    void update(){
        if(status==null)return;
        BridgeService s=BridgeService.instance;
        status.setText((s!=null?"● Accessibility enabled":"○ Accessibility not connected")+"\n"+(s!=null?s.summary():"MQTT inactive"));
        if(screenModeStatus!=null){
            screenModeStatus.setText(s!=null&&s.screenMode!=null?s.screenMode.status():store.bool(BridgeScreenMode.PREF,false)?"Enable Accessibility to use automatic screen control":"Off");
        }
        if(phoneVoltage!=null){
            double value=store.reading(PhoneBatteryVoltage.KEY).optDouble("value",Double.NaN);
            if(s==null){
                try{Intent battery=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));Double v=battery==null?null:PhoneBatteryVoltage.volts(battery.getIntExtra(BatteryManager.EXTRA_VOLTAGE,-1));value=v==null?Double.NaN:v;}catch(Exception ignored){value=Double.NaN;}
            }
            phoneVoltage.setText("Phone battery voltage: "+(Double.isFinite(value)?VehicleTelemetry.format(value)+" V":"Unavailable"));
        }
        if(mqttStatus!=null){
            String state=s!=null&&s.mqtt!=null?s.mqtt.status:store.bool("remote",false)?"Settings saved · enable Accessibility to connect":"MQTT disconnected";
            mqttStatus.setText(state);mqttStatus.setTextColor(state.contains("connected • ready")?TEAL:INK);
            if(haStatus!=null){
                String ds=s!=null&&s.mqtt!=null?s.mqtt.haStatus:"Home Assistant discovery waits for MQTT connection";
                haStatus.setText(ds);haStatus.setTextColor(ds.startsWith("Home Assistant discovery published")?TEAL:MUTED);
            }
        }
        for(int i=0;i<recipeStates.length;i++)if(recipeStates[i]!=null){int n=store.recipe(Store.COMMANDS[i]).length();recipeStates[i].setText(store.automatic(Store.COMMANDS[i])?("Built-in VW layout"+(n>0?" · "+n+" saved fallback steps":"")):n>0?n+" saved step"+(n==1?"":"s")+" · tap to review":"Not recorded");}
        if(quickState!=null){
            org.json.JSONObject state=store.reading("climate"),lim=store.reading("charge_limit_percent"),temp=store.reading("climate_target_c");
            quickState.setText("Climate: "+(state.has("value")?(state.optInt("value")==1?"On":"Off"):"Not read")+"\nCharging limit: "+(lim.has("value")?lim.optInt("value")+"%":"Not read")+(temp.has("value")?"\nTarget: "+VehicleTelemetry.format(temp.optDouble("value"))+" °C":""));
        }
        for(RefreshUi ui:refreshUis.values())ui.update(s);
        if(chargingValues!=null){
            StringBuilder v=new StringBuilder();v.append("Status: ").append(store.reading("charging_status").optString("value","Not read yet"));
            org.json.JSONObject mode=store.reading("charging_mode");
            v.append("\nMode: ").append(mode.optString("value","Not shown"));
            for(int i=0;i<VwChargingReading.KEYS.length;i++){
                org.json.JSONObject reading=store.reading(VwChargingReading.KEYS[i]);v.append("\n").append(VwChargingReading.LABELS[i]).append(": ");
                if(reading.has("value"))v.append(VehicleTelemetry.displayWhole(reading.optDouble("value"))).append(" ").append(VwChargingReading.UNITS[i]);
                else v.append(reading.has("timestamp")?"Not shown":"Not read yet");
            }
            long when=store.reading("charging_status").optLong("timestamp");
            if(when>0)v.append("\nLast read: ").append(new java.text.SimpleDateFormat("dd MMM HH:mm",java.util.Locale.getDefault()).format(new java.util.Date(when)));
            chargingValues.setText(v.toString());
        }
        if(vehicleValues!=null){
            StringBuilder v=new StringBuilder();for(String key:VehicleTelemetry.KEYS){org.json.JSONObject reading=store.reading(key);v.append(VehicleTelemetry.label(key)).append(": ");
                if(reading.has("value")){v.append(VehicleTelemetry.displayWhole(reading.optDouble("value"))).append(" ").append(VehicleTelemetry.unit(key));long time=reading.optLong("timestamp");if(time>0)v.append("  ·  ").append(new java.text.SimpleDateFormat("dd MMM HH:mm",java.util.Locale.getDefault()).format(new java.util.Date(time)));}
                else v.append("Not read yet");v.append("\n");
            }vehicleValues.setText(v.toString().trim());
        }
        if(locationValues!=null){
            org.json.JSONObject location=store.reading(LocationShare.KEY);
            if(location.has("latitude")&&location.has("longitude")){
                String address=location.optString("address","");
                locationValues.setText((address.isEmpty()?"":address+"\n")+location.optString("latitude")+", "+location.optString("longitude")
                    +"\nLast read: "+new java.text.SimpleDateFormat("dd MMM HH:mm",java.util.Locale.getDefault()).format(new java.util.Date(location.optLong("timestamp"))));
            }else locationValues.setText("Not read yet");
        }
        String l=store.get("log","");log.setText(l.isEmpty()?"No activity yet.":l);
    }
    @Override protected void onResume(){super.onResume();h.removeCallbacks(refresh);h.post(refresh);}
    @Override protected void onPause(){h.removeCallbacks(refresh);super.onPause();}
}
