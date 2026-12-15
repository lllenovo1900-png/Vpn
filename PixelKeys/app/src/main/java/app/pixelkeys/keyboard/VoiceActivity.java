package app.pixelkeys.keyboard;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.View;
import android.widget.*;

/** Explicit foreground fallback. No automatic insertion into an unrelated editor. */
public final class VoiceActivity extends Activity {
    private OfflineSpeech engine;
    private OfflineSpeech.Session session;
    private TextView status,result;
    private Button start,stop,copy;
    private Spinner language;
    private int generation;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);engine=new OfflineSpeech(this);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        int p=(int)(24*getResources().getDisplayMetrics().density);root.setPadding(p,p*2,p,p);
        ScrollView scroll=new ScrollView(this);scroll.addView(root);setContentView(scroll);
        TextView title=new TextView(this);title.setText("Офлайн-диктовка");title.setTextSize(26);root.addView(title);
        language=new Spinner(this);language.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Русский","English"}));root.addView(language);
        status=new TextView(this);status.setTextSize(18);status.setText("Нажмите «Начать». Дождитесь сообщения «Говорите».");root.addView(status);
        start=new Button(this);start.setText("Начать");root.addView(start);start.setOnClickListener(v->begin());
        stop=new Button(this);stop.setText("Завершить");root.addView(stop);stop.setEnabled(false);stop.setOnClickListener(v->{if(session!=null){session.stop();status.setText("Обработка…");stop.setEnabled(false);}});
        result=new TextView(this);result.setTextSize(22);result.setTextIsSelectable(true);root.addView(result);
        copy=new Button(this);copy.setText("Копировать текст");root.addView(copy);copy.setEnabled(false);
        copy.setOnClickListener(v->{ClipboardManager c=getSystemService(ClipboardManager.class);if(c!=null)c.setPrimaryClip(ClipData.newPlainText("Диктовка",result.getText()));Toast.makeText(this,"Текст скопирован",Toast.LENGTH_SHORT).show();});
        Button back=new Button(this);back.setText("Закрыть");root.addView(back);back.setOnClickListener(v->finish());
    }
    private void begin(){
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},12);return;}
        if(session!=null)return;
        final int token=++generation;
        start.setEnabled(false);stop.setEnabled(true);language.setEnabled(false);copy.setEnabled(false);result.setText("");status.setText("Подготовка модели…");
        session=engine.start(language.getSelectedItemPosition()==0?"ru":"en",new OfflineSpeech.Callback(){
            public void status(String text){if(token==generation)status.setText(text);}
            public void result(String text){if(token!=generation)return;reset();result.setText(text);copy.setEnabled(!text.isBlank());status.setText(text.isBlank()?"Речь не распознана. Попробуйте ещё раз.":"Готово. Текст можно скопировать.");}
            public void error(String text){if(token!=generation)return;reset();status.setText(text);}
        });
    }
    private void reset(){session=null;start.setEnabled(true);stop.setEnabled(false);language.setEnabled(true);}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==12&&g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED)begin();}
    @Override protected void onPause(){super.onPause();if(session!=null){generation++;session.cancel();reset();status.setText("Запись остановлена.");}}
    @Override protected void onDestroy(){engine.close();super.onDestroy();}
}
