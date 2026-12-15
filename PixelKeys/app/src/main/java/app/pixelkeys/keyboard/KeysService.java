package app.pixelkeys.keyboard;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;

public final class KeysService extends InputMethodService {
    private boolean ru=true, upper=false, symbols=false, emoji=false, split=false, numberRow=true;
    private boolean privateEditor=true, listening=false, visible=false;
    private int generation=0, selectionStart=-1, selectionEnd=-1;
    private int background, keyColor, specialColor, accentColor, textColor;
    private LinearLayout panel;
    private TextView mic, status;
    private SpeechRecognizer speech;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Runnable voiceTimeout;
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private android.content.SharedPreferences prefs(){return getSharedPreferences("keys",MODE_PRIVATE);}
    @Override public void onCreate(){super.onCreate();ru=prefs().getBoolean("ru",true);split=prefs().getBoolean("split",false);numberRow=prefs().getBoolean("numberRow",true);}
    @Override public boolean onEvaluateFullscreenMode(){return false;}
    @Override public View onCreateInputView(){
        panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(5),dp(5),dp(5),dp(5));render();return panel;
    }
    @Override public void onStartInput(EditorInfo e,boolean restarting){
        cancelVoice();super.onStartInput(e,restarting);
        privateEditor=e==null||KeyModel.privateField(e.inputType)||(e.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0||(e.inputType&InputType.TYPE_MASK_CLASS)!=InputType.TYPE_CLASS_TEXT;
        selectionStart=e==null?-1:e.initialSelStart;selectionEnd=e==null?-1:e.initialSelEnd;
        upper=false;emoji=false;symbols=e!=null&&((e.inputType&15)==InputType.TYPE_CLASS_NUMBER||(e.inputType&15)==InputType.TYPE_CLASS_PHONE);
    }
    @Override public void onStartInputView(EditorInfo e,boolean restarting){super.onStartInputView(e,restarting);visible=true;render();}
    @Override public void onFinishInputView(boolean finishing){visible=false;cancelVoice();super.onFinishInputView(finishing);}
    @Override public void onFinishInput(){visible=false;cancelVoice();super.onFinishInput();}
    @Override public void onDestroy(){cancelVoice();handler.removeCallbacksAndMessages(null);super.onDestroy();}
    @Override public void onUpdateSelection(int oldS,int oldE,int newS,int newE,int cs,int ce){super.onUpdateSelection(oldS,oldE,newS,newE,cs,ce);selectionStart=newS;selectionEnd=newE;}
    private void palette(){
        boolean dark=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        background=dark?0xff171a20:0xffe9eef8;keyColor=dark?0xff30343c:0xfffbfcff;specialColor=dark?0xff414b5b:0xffd5e0f0;textColor=dark?0xffe7eaf0:0xff202631;
        accentColor=dark?0xff394f75:0xffc2d7ff;
        if(Build.VERSION.SDK_INT>=31){accentColor=getColor(dark?android.R.color.system_accent1_700:android.R.color.system_accent1_100);}
    }
    private GradientDrawable rounded(int c){GradientDrawable g=new GradientDrawable();g.setColor(c);g.setCornerRadius(dp(13));return g;}
    private TextView key(String title,String description,float weight,int color,LinearLayout row,Runnable press){
        TextView v=new TextView(this);v.setText(title);v.setTextSize(title.length()>5?15:20);v.setTextColor(textColor);v.setGravity(Gravity.CENTER);v.setTypeface(Typeface.DEFAULT,Typeface.NORMAL);v.setMaxLines(1);v.setContentDescription(description);v.setClickable(true);v.setFocusable(true);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x335b85bb),rounded(color),rounded(0xffffffff)));
        int h=getResources().getConfiguration().screenWidthDp>=600?52:46;
        if(row.getTag()!=null)h=38;
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(h),weight);p.setMargins(dp(2),dp(2),dp(2),dp(2));row.addView(v,p);v.setOnClickListener(w->{w.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);press.run();});return v;
    }
    private LinearLayout row(boolean toolbar){LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER);if(toolbar)r.setTag("toolbar");panel.addView(r,new LinearLayout.LayoutParams(-1,-2));return r;}
    private void gap(LinearLayout r,float weight){r.addView(new View(this),new LinearLayout.LayoutParams(0,1,weight));}
    private void render(){
        if(panel==null)return;palette();panel.setBackgroundColor(background);panel.removeAllViews();
        LinearLayout top=row(true);
        key("⚙","Настройки",.8f,specialColor,top,()->{cancelVoice();Intent i=new Intent(this,SetupActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);try{startActivity(i);}catch(Exception ignored){message("Откройте Pixel Keys из меню приложений.");}});
        key(split?"▣":"◫","Разделить клавиатуру",.8f,specialColor,top,()->{cancelVoice();split=!split;prefs().edit().putBoolean("split",split).apply();render();});
        key("123","Цифровой ряд",.9f,specialColor,top,()->{cancelVoice();numberRow=!numberRow;prefs().edit().putBoolean("numberRow",numberRow).apply();render();});
        key("☺","Эмодзи",.8f,specialColor,top,()->{cancelVoice();emoji=!emoji;symbols=false;render();});
        key("←","Курсор влево",.7f,specialColor,top,()->cursor(KeyEvent.KEYCODE_DPAD_LEFT));
        key("→","Курсор вправо",.7f,specialColor,top,()->cursor(KeyEvent.KEYCODE_DPAD_RIGHT));
        mic=key(listening?"■":"🎙","Голосовой ввод",.9f,accentColor,top,()->{if(listening)stopVoice();else startVoice();});mic.setEnabled(!privateEditor);mic.setAlpha(privateEditor?.45f:1f);
        status=new TextView(this);status.setTextColor(textColor);status.setTextSize(13);status.setGravity(Gravity.CENTER);status.setPadding(0,dp(3),0,dp(3));status.setVisibility(listening?View.VISIBLE:View.GONE);if(listening)status.setText("Говорите…");panel.addView(status);
        if(!privateEditor){
            LinearLayout edit=row(true);key("Выделить","Выделить всё",1,specialColor,edit,()->contextAction(android.R.id.selectAll));
            key("Копировать","Копировать",1,specialColor,edit,()->contextAction(android.R.id.copy));
            key("Вставить","Вставить",1,specialColor,edit,()->contextAction(android.R.id.paste));
        }
        if(numberRow&&!symbols&&!emoji){LinearLayout n=row(true);for(String s:"1 2 3 4 5 6 7 8 9 0".split(" "))key(s,s,1,keyColor,n,()->commit(s));}
        String[][] rows=KeyModel.rows(ru,symbols,emoji);
        for(int i=0;i<rows.length;i++){
            LinearLayout r=row(false);String[] line=rows[i];
            if(i==2&&!symbols&&!emoji)key(upper?"⇧":"↑","Заглавные буквы",1.1f,accentColor,r,()->{cancelVoice();upper=!upper;render();});
            for(int j=0;j<line.length;j++){if(split&&getResources().getConfiguration().screenWidthDp>=600&&j==line.length/2)gap(r,2.4f);
                String s=KeyModel.label(line[j],upper&&!emoji&&!symbols);key(s,s,1,keyColor,r,()->commit(s));}
            if(i==2)key("⌫","Удалить",1.2f,specialColor,r,this::backspace);
        }
        LinearLayout bottom=row(false);
        key(symbols||emoji?"АБВ":"?123","Символы или буквы",1.4f,specialColor,bottom,()->{cancelVoice();symbols=!(symbols||emoji);emoji=false;render();});
        TextView lang=key(ru?"RU":"EN","Переключить язык",1.1f,specialColor,bottom,()->{cancelVoice();ru=!ru;prefs().edit().putBoolean("ru",ru).apply();symbols=false;emoji=false;render();});
        lang.setOnLongClickListener(v->{cancelVoice();getSystemService(InputMethodManager.class).showInputMethodPicker();return true;});
        key(",",",",.7f,keyColor,bottom,()->commit(","));
        key(ru?"Русский":"English","Пробел",4.2f,keyColor,bottom,()->commit(" "));
        key(".",".",.7f,keyColor,bottom,()->commit("."));
        key("↵","Ввод",1.4f,accentColor,bottom,this::enter);
    }
    private void commit(String s){cancelVoice();InputConnection c=getCurrentInputConnection();if(c!=null)c.commitText(s,1);if(upper&&!symbols&&!emoji){upper=false;render();}}
    private void backspace(){cancelVoice();InputConnection c=getCurrentInputConnection();if(c!=null){if(selectionStart>=0&&selectionEnd>=0&&selectionStart!=selectionEnd)c.commitText("",1);else if(!c.deleteSurroundingTextInCodePoints(1,0))sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);}}
    private void cursor(int code){cancelVoice();sendDownUpKeyEvents(code);}
    private void contextAction(int id){cancelVoice();InputConnection c=getCurrentInputConnection();if(c!=null)c.performContextMenuAction(id);}
    private void enter(){cancelVoice();EditorInfo e=getCurrentInputEditorInfo();InputConnection c=getCurrentInputConnection();if(c==null)return;if(e!=null&&(e.imeOptions&EditorInfo.IME_FLAG_NO_ENTER_ACTION)==0){int a=e.imeOptions&EditorInfo.IME_MASK_ACTION;if(a!=EditorInfo.IME_ACTION_NONE&&a!=EditorInfo.IME_ACTION_UNSPECIFIED&&c.performEditorAction(a))return;}c.commitText("\n",1);}
    private void message(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private void voiceState(String s){if(mic!=null){mic.setText(listening?"■":"🎙");mic.setContentDescription(listening?"Остановить диктовку":"Голосовой ввод");}if(status!=null){status.setVisibility(listening?View.VISIBLE:View.GONE);status.setText(s);}}
    private void cancelVoice(){
        ++generation;listening=false;
        if(voiceTimeout!=null){handler.removeCallbacks(voiceTimeout);voiceTimeout=null;}
        SpeechRecognizer old=speech;speech=null;if(old!=null){try{old.cancel();}catch(Exception ignored){}try{old.destroy();}catch(Exception ignored){}}
        voiceState("");
    }
    private void stopVoice(){if(speech!=null)try{speech.stopListening();voiceState("Распознавание…");}catch(Exception e){cancelVoice();message("Не удалось завершить диктовку.");}}
    private void startVoice(){
        if(!visible||privateEditor||getCurrentInputConnection()==null)return;
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){message("Откройте настройки Pixel Keys и разрешите микрофон.");return;}
        cancelVoice();
        boolean local=Build.VERSION.SDK_INT>=31&&SpeechRecognizer.isOnDeviceRecognitionAvailable(this);
        boolean allowNetwork=prefs().getBoolean("networkVoice",false);
        if(!local&&!allowNetwork){message("Офлайн-распознавание недоступно. Проверьте языковые пакеты или настройки голосового ввода.");return;}
        if(!local&&!SpeechRecognizer.isRecognitionAvailable(this)){message("Служба распознавания речи не установлена.");return;}
        final int token=generation;
        try{
            speech=local?SpeechRecognizer.createOnDeviceSpeechRecognizer(this):SpeechRecognizer.createSpeechRecognizer(this);
            speech.setRecognitionListener(new RecognitionListener(){
                private boolean valid(){return token==generation&&visible&&!privateEditor&&listening;}
                public void onReadyForSpeech(Bundle p){if(valid())voiceState("Говорите…");}
                public void onBeginningOfSpeech(){}
                public void onRmsChanged(float v){}
                public void onBufferReceived(byte[] b){}
                public void onEndOfSpeech(){if(valid())voiceState("Распознавание…");}
                public void onPartialResults(Bundle b){}
                public void onEvent(int t,Bundle b){}
                public void onError(int e){if(!valid())return;cancelVoice();message(e==SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS?"Нет разрешения на микрофон.":e==SpeechRecognizer.ERROR_NO_MATCH?"Речь не распознана.":e==SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED||e==SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE?"Язык распознавания недоступен. Проверьте языковой пакет.":"Ошибка распознавания: "+e);}
                public void onResults(Bundle b){if(!valid())return;ArrayList<String> results=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);String text=results==null||results.isEmpty()?null:results.get(0);InputConnection c=getCurrentInputConnection();cancelVoice();if(text!=null&&!text.isBlank()&&c!=null)c.commitText(text,1);else message("Речь не распознана.");}
            });
            Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE,ru?"ru-RU":"en-US").putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
            if(local)i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
            listening=true;voiceState("Подготовка микрофона…");speech.startListening(i);
            voiceTimeout=()->{if(token==generation&&listening){cancelVoice();message("Время диктовки истекло.");}};handler.postDelayed(voiceTimeout,60000);
        }catch(Exception e){cancelVoice();message("Не удалось запустить голосовой ввод.");}
    }
}
