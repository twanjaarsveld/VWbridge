package nl.twanjaarsveld.vwbridge;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.widget.*;
import android.text.InputType;
import org.json.JSONObject;

/** Explicit user-owned Android share target. No map scraping or external geocoding. */
public class LocationShareActivity extends Activity {
    private boolean saved;
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        Intent intent=getIntent();
        CharSequence shared=Intent.ACTION_SEND.equals(intent.getAction())?intent.getCharSequenceExtra(Intent.EXTRA_TEXT):null;
        // The automatic path is gated by a live, one-shot map job that selected this
        // exact share target. Ordinary external shares always retain manual confirmation.
        if(shared!=null){
            BridgeService service=BridgeService.instance;
            if(service!=null&&service.locationRun!=null&&service.locationRun.acceptShare(LocationShare.parse(shared.toString()))){
                saved=true;finish();return;
            }
        }
        // The same screen also handles a manually pasted URL from the bridge.
        showInput(shared==null?"":shared.toString(),shared!=null);
    }
    private void showInput(String input,boolean fromShare){
        if(isFinishing()||saved)return;
        LocationShare location=LocationShare.parse(input);
        if(location!=null){confirm(location);return;}
        LinearLayout form=new LinearLayout(this);form.setOrientation(1);int pad=(int)(20*getResources().getDisplayMetrics().density);form.setPadding(pad,0,pad,0);
        EditText link=new EditText(this);link.setHint("Paste Volkswagen Maps link");
        link.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        link.setMaxLines(3);if(input.length()<=8192)link.setText(input);form.addView(link);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Import vehicle location")
            .setMessage(fromShare?"No explicit GPS coordinates found. Share the Google Maps pin from Volkswagen or paste its link below.":"In Volkswagen: Map → car → Share → Copy link. Paste the link here.")
            .setView(form).setNegativeButton("Cancel",(d,w)->finish()).setPositiveButton("Next",null).create();
        dialog.setOnCancelListener(d->finish());dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            LocationShare parsed=LocationShare.parse(link.getText().toString());
            if(parsed==null){link.setError("A Google Maps pin with valid coordinates is required");return;}
            dialog.dismiss();confirm(parsed);
        });
    }
    private void confirm(LocationShare location){
        LinearLayout form=new LinearLayout(this);form.setOrientation(1);int pad=(int)(20*getResources().getDisplayMetrics().density);form.setPadding(pad,0,pad,0);
        TextView coords=new TextView(this);coords.setText("Latitude: "+location.latitude+"\nLongitude: "+location.longitude);coords.setTextIsSelectable(true);form.addView(coords);
        EditText address=new EditText(this);address.setHint("Address (optional)");
        address.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS);
        address.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(250)});form.addView(address);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Save vehicle location")
            .setMessage("Save this position and sync it to your configured MQTT broker. It will be shown as the last shared position in Home Assistant.")
            .setView(form).setNegativeButton("Cancel",(d,w)->finish()).setPositiveButton("Save & sync",null).create();
        dialog.setOnCancelListener(d->finish());dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(saved)return;
            try{
                JSONObject reading=location.reading(System.currentTimeMillis(),address.getText().toString());
                Store store=new Store(this);store.reading(LocationShare.KEY,reading);saved=true;
                store.log("Vehicle GPS location imported; MQTT sync pending until connected");
                BridgeService service=BridgeService.instance;
                if(service!=null&&service.mqtt!=null)service.mqtt.publishLocation();
                Toast.makeText(this,"Vehicle location saved",Toast.LENGTH_SHORT).show();
                dialog.dismiss();finish();
            }catch(Exception e){Toast.makeText(this,"Could not save location",Toast.LENGTH_SHORT).show();}
        });
    }
}
