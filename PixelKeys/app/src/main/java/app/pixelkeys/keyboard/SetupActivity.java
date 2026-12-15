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
        addText("Клавиатура для Android · 0.1 beta",16,false);
        addText("Настройка",23,true);
        addButton("1. Включить клавиатуру",()->startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)),true);
        addButton("2. Выбрать Pixel Keys",()->getSystemService(InputMethodManager.class).showInputMethodPicker(),false);
        addText("Голосовой ввод",23,true);
        status=addText("",15,false);
        addButton("Разрешить микрофон",()->requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},10),true);
        Switch network=new Switch(this);network.setText("Разрешить системное онлайн-распознавание");network.setTextColor(fg);
        network.setChecked(getSharedPreferences("keys",MODE_PRIVATE).getBoolean("networkVoice",false));
        network.setOnCheckedChangeListener((v,checked)->getSharedPreferences("keys",MODE_PRIVATE).edit().putBoolean("networkVoice",checked).apply());
        root.addView(network);
        addText("По умолчанию используется распознавание на устройстве, если оно доступно. При включении онлайн-режима системная служба речи может передавать аудио поставщику. Pixel Keys не хранит текст ввода и не имеет собственного сетевого разрешения.",15,false);
        addText("Проверка ввода",23,true);
        EditText test=new EditText(this);test.setHint("Напишите или продиктуйте текст");test.setTextColor(fg);test.setHintTextColor(dark?0xffaeb8c9:0xff566375);test.setMinLines(3);test.setGravity(android.view.Gravity.TOP);test.setPadding(dp(16),dp(12),dp(16),dp(12));test.setBackground(shape(card));
        test.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);root.addView(test,new LinearLayout.LayoutParams(-1,-2));root.setFocusableInTouchMode(true);root.requestFocus();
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
