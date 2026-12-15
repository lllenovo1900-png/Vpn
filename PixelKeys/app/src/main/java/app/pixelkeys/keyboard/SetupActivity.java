package app.pixelkeys.keyboard;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;

public final class SetupActivity extends Activity {
    private TextView status;
    private LinearLayout root;
    private int fg, bg, card, accent;
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        boolean dark=(getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        fg=dark?0xffe6e9f1:0xff20242c; bg=dark?0xff12151b:0xfff5f7fc; card=dark?0xff303641:0xffe2e8f3;
        accent=Build.VERSION.SDK_INT>=31?getColor(dark?android.R.color.system_accent1_200:android.R.color.system_accent1_100):(dark?0xffaac7fa:0xffc7dcff);
        getWindow().setStatusBarColor(bg); getWindow().setNavigationBarColor(bg);
        if(!dark)getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(bg);
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(24),dp(44),dp(24),dp(32));scroll.addView(root);
        setContentView(scroll);
        addText("Pixel Keys",34,true);
        addText("Клавиатура для Android · 3.1.1 beta",16,false);
        addText("Настройка",23,true);
        addButton("1. Включить клавиатуру",()->startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)),true);
        addButton("2. Выбрать Pixel Keys",()->getSystemService(InputMethodManager.class).showInputMethodPicker(),false);
        addText("Проверка ввода",23,true);
        EditText test=new EditText(this);test.setHint("Напишите или продиктуйте текст");test.setContentDescription("Поле проверки");test.setTextColor(fg);test.setHintTextColor(dark?0xffaeb8c9:0xff566375);test.setMinLines(2);test.setGravity(android.view.Gravity.TOP);test.setPadding(dp(16),dp(12),dp(16),dp(12));test.setBackground(shape(card));
        test.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);root.addView(test,new LinearLayout.LayoutParams(-1,-2));root.setFocusableInTouchMode(true);root.requestFocus();
        addText("Размер и внешний вид",23,true);
        choice("Тема","theme",new String[]{"Система","Светлая","Тёмная","Чёрная","Material You"},4);
        slider("Высота клавиатуры","height",75,140,100,"%");
        slider("Размер букв","font",75,140,100,"%");
        slider("Скругление клавиш","radius",0,24,12," dp");
        toggle("Цифровой ряд","numberRow",false);
        toggle("Разделённая клавиатура на планшете","split",false);
        addText("Ввод",23,true);
        choice("Начальный язык","initialLanguage",new String[]{"Русский","English","Последний выбранный"},2);
        toggle("Вибрация клавиш","haptic",true);
        toggle("Звук клавиш","sound",false);
        toggle("Автоматическая заглавная буква","autoCaps",true);
        toggle("Подсказки слов (офлайн)","suggestions",true);
        toggle("Пробел после ! и ?","autoSpace",false);
        toggle("Дополнительные символы при удержании","longPress",true);
        addText("Голосовой ввод",23,true);
        status=addText("",15,false);
        addButton("Разрешить микрофон",()->requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},10),true);
        choice("Движок диктовки","voiceEngineV2",new String[]{"Whisper — качество (до 30 секунд)","Vosk — быстрый потоковый"},1);
        toggle("Завершать после паузы в речи","voiceAutoEnd",true);
        addButton("Скорость последней диктовки",()->{android.content.SharedPreferences d=getSharedPreferences("voice_diagnostics",MODE_PRIVATE);String engine=d.getString("engine","");new android.app.AlertDialog.Builder(this).setTitle("Диагностика скорости").setMessage(engine.isEmpty()?"Пока нет завершённой диктовки.":engine+"\nПодготовка: "+d.getLong("readyMs",0)+" мс\nЗавершение распознавания: "+d.getLong("decodeMs",0)+" мс").setPositiveButton("OK",null).show();},false);
        choice("Язык диктовки","voiceLanguage",new String[]{"Язык клавиатуры","Русский","English"},0);
        addText("Встроенные русская и английская модели. Интернет и служба Google не нужны. При первом запуске модель распаковывается в память устройства. Нажмите микрофон, говорите, затем нажмите ■ для вставки текста. Записи и история ввода не сохраняются.",15,false);
        addButton("Проверить микрофон / отдельная диктовка",()->startActivity(new Intent(this,VoiceActivity.class)),true);
        addButton("Сбросить размеры",()->{getSharedPreferences("keys",MODE_PRIVATE).edit().remove("height").remove("font").remove("radius").apply();recreate();},false);
    }
    private void toggle(String title,String id,boolean fallback){
        Switch sw=new Switch(this);sw.setText(title);sw.setTextColor(fg);sw.setPadding(0,dp(8),0,dp(8));
        sw.setChecked(getSharedPreferences("keys",MODE_PRIVATE).getBoolean(id,fallback));
        sw.setOnCheckedChangeListener((v,checked)->getSharedPreferences("keys",MODE_PRIVATE).edit().putBoolean(id,checked).apply());root.addView(sw);
    }
    private void slider(String title,String id,int min,int max,int fallback,String unit){
        int value=Math.max(min,Math.min(max,getSharedPreferences("keys",MODE_PRIVATE).getInt(id,fallback)));
        TextView label=addText(title+" · "+value+unit,16,false);
        SeekBar bar=new SeekBar(this);bar.setMax(max-min);bar.setProgress(value-min);root.addView(bar);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int progress,boolean user){label.setText(title+" · "+(progress+min)+unit);if(user)getSharedPreferences("keys",MODE_PRIVATE).edit().putInt(id,progress+min).apply();}
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
        });
    }
    private void choice(String title,String id,String[] options,int fallback){
        int selected=Math.max(0,Math.min(options.length-1,getSharedPreferences("keys",MODE_PRIVATE).getInt(id,fallback)));
        addButton(title+" · "+options[selected],()->new android.app.AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(options,selected,(d,w)->{
            getSharedPreferences("keys",MODE_PRIVATE).edit().putInt(id,w).apply();d.dismiss();recreate();
        }).setNegativeButton("Отмена",null).show(),false);
    }
    private GradientDrawable shape(int color){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(22));return d;}
    private TextView addText(String text,int size,boolean bold){TextView t=new TextView(this);t.setText(text);t.setTextColor(fg);t.setTextSize(size);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);t.setPadding(0,dp(10),0,dp(8));root.addView(t);return t;}
    private void addButton(String text,Runnable action,boolean primary){
        TextView t=new TextView(this);t.setText(text);t.setTextColor(primary?0xff172c48:fg);t.setTextSize(16);t.setGravity(android.view.Gravity.CENTER);t.setMinHeight(dp(52));t.setBackground(shape(primary?accent:card));t.setClickable(true);t.setFocusable(true);t.setOnClickListener(v->action.run());LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,dp(6),0,dp(6));root.addView(t,p);
    }
    @Override protected void onResume(){super.onResume();refresh();}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);refresh();}
    private void refresh(){if(status!=null)status.setText(checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED?"Микрофон разрешён. Нажмите 🎙 на клавиатуре.":"Для диктовки предоставьте разрешение на микрофон.");}
}
