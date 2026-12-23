package io.newman.guide;

import android.app.Activity;
import android.os.Bundle;
import android.provider.Settings;
import android.content.Intent;
import android.view.View;
import android.widget.*;
import android.graphics.Color;
import android.text.InputType;

public class MainActivity extends Activity {
    private TextView state;
    private EditText token;
    private Spinner goal;
    private LinearLayout panel;
    private int dp(int n){return (int)(getResources().getDisplayMetrics().density*n);}
    private TextView text(String label,int size){
        TextView t=new TextView(this);
        t.setText(label); t.setTextSize(size); t.setTextColor(Color.rgb(20,42,56));
        t.setPadding(0,dp(10),0,dp(10)); panel.addView(t); return t;
    }
    private void button(String label,View.OnClickListener listener){
        Button b=new Button(this); b.setText(label); b.setAllCaps(false);
        b.setOnClickListener(listener); b.setFilterTouchesWhenObscured(true); panel.addView(b);
    }
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        ScrollView scroll=new ScrollView(this); panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL); panel.setPadding(dp(20),dp(44),dp(20),dp(42));
        scroll.addView(panel); setContentView(scroll);
        text("Newman Guide",30);
        state=text("",16);
        text("Start shares cropped Settings menu labels with Codex via Termux. Up to six steps in three minutes. English menus only. Guide opens pages and scrolls. You change settings yourself.",16);
        button("1   Open Accessibility settings",v->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        text("2   Start guide.py in Termux. Enter its session code.",16);
        token=new EditText(this); token.setHint("Session code"); token.setSaveEnabled(false);
        token.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        token.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO); panel.addView(token);
        text("3   Choose a destination",16);
        goal=new Spinner(this);
        goal.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,Guide.GOALS));
        panel.addView(goal);
        button("Start guided navigation",v->{
            String pin=token.getText().toString();
            if(Guide.instance==null){state.setText("Enable Newman Guide in Accessibility first.");return;}
            if(!pin.matches("[0-9]{10}")){state.setText("Enter the ten-digit code from Termux.");return;}
            token.setText("");
            Guide.instance.begin(pin,goal.getSelectedItem().toString());
        });
        button("Stop session",v->{if(Guide.instance!=null)Guide.instance.stop("Stopped by user");refresh();});
    }
    void refresh(){state.setText(Guide.instance==null?"Access is off":Guide.message);}
    @Override public void onResume(){super.onResume();refresh();}
}
