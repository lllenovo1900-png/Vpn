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
    private boolean ru=true, upper=false, symbols=false, emoji=false, split=false, numberRow=false, toolsOpen=false;
    private int keyHeight, fontSize, radius;
    private boolean voiceLocal, voiceFallback;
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
    @Override public void onCreate(){super.onCreate();ru=prefs().getBoolean("ru",true);split=prefs().getBoolean("split",false);numberRow=prefs().getBoolean("numberRow",false);}
    @Override public boolean onEvaluateFullscreenMode(){return false;}
    @Override public View onCreateInputView(){
        panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(5),dp(5),dp(5),dp(5));render();return panel;
    }
    @Override public void onStartInput(EditorInfo e,boolean restarting){
        cancelVoice();super.onStartInput(e,restarting);
        privateEditor=e==null||KeyModel.privateField(e.inputType)||(e.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0||(e.inputType&InputType.TYPE_MASK_CLASS)!=InputType.TYPE_CLASS_TEXT;
        selectionStart=e==null?-1:e.initialSelStart;selectionEnd=e==null?-1:e.initialSelEnd;
        upper=shouldAutoCap();emoji=false;toolsOpen=false;symbols=e!=null&&((e.inputType&15)==InputType.TYPE_CLASS_NUMBER||(e.inputType&15)==InputType.TYPE_CLASS_PHONE);
    }
    @Override public void onStartInputView(EditorInfo e,boolean restarting){
        super.onStartInputView(e,restarting);visible=true;
        int language=prefs().getInt("initialLanguage",2);
        if(language!=2)ru=language==0;
        split=prefs().getBoolean("split",false);numberRow=prefs().getBoolean("numberRow",false);render();
    }
    private boolean shouldAutoCap(){
        if(privateEditor||!prefs().getBoolean("autoCaps",true))return false;
        InputConnection c=getCurrentInputConnection();EditorInfo e=getCurrentInputEditorInfo();
        return c!=null&&e!=null&&(c.getCursorCapsMode(e.inputType)&(android.text.TextUtils.CAP_MODE_CHARACTERS|android.text.TextUtils.CAP_MODE_WORDS|android.text.TextUtils.CAP_MODE_SENTENCES))!=0;
    }
    @Override public void onFinishInputView(boolean finishing){visible=false;cancelVoice();super.onFinishInputView(finishing);}
    @Override public void onFinishInput(){visible=false;cancelVoice();super.onFinishInput();}
    @Override public void onDestroy(){cancelVoice();handler.removeCallbacksAndMessages(null);super.onDestroy();}
    @Override public void onUpdateSelection(int oldS,int oldE,int newS,int newE,int cs,int ce){super.onUpdateSelection(oldS,oldE,newS,newE,cs,ce);selectionStart=newS;selectionEnd=newE;}
    private void palette(){
        int theme=prefs().getInt("theme",4);
        boolean dark=theme==2||theme==3||((theme==0||theme==4)&&(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES);
        background=dark?0xff14171d:0xffe9eef8;keyColor=dark?0xff303238:0xfffbfcff;specialColor=dark?0xff23262d:0xffd5e0f0;textColor=dark?0xfff0f1f5:0xff202631;
        accentColor=dark?0xff80cbc4:0xffb5d8ff;
        if(theme==3){background=0xff000000;keyColor=0xff292929;specialColor=0xff161616;}
        if(theme==4&&Build.VERSION.SDK_INT>=31){accentColor=getColor(dark?android.R.color.system_accent1_200:android.R.color.system_accent1_100);}
        int heightScale=KeyModel.scale(prefs().getInt("height",100));
        int available=getResources().getConfiguration().screenHeightDp;
        int base=getResources().getConfiguration().screenWidthDp>=600?60:46;
        keyHeight=Math.max(26,Math.min(base*heightScale/100,Math.max(26,(available*65/100-105)/(numberRow?5:4))));
        fontSize=22*KeyModel.scale(prefs().getInt("font",100))/100;
        radius=Math.max(0,Math.min(24,prefs().getInt("radius",12)));
    }
    private GradientDrawable rounded(int c){GradientDrawable g=new GradientDrawable();g.setColor(c);g.setCornerRadius(dp(radius));return g;}
    private TextView key(String title,String description,float weight,int color,LinearLayout row,Runnable press){
        TextView v=new TextView(this);v.setText(title);v.setTextSize(title.length()>5?Math.min(fontSize,16):fontSize);v.setTextColor(color==accentColor?0xff173338:textColor);v.setGravity(Gravity.CENTER);v.setTypeface(Typeface.DEFAULT,Typeface.NORMAL);v.setMaxLines(1);v.setContentDescription(description);v.setClickable(true);v.setFocusable(false);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x335b85bb),rounded(color),rounded(0xffffffff)));
        int h=row.getTag()!=null?Math.min(38,keyHeight):keyHeight;
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(h),weight);p.setMargins(dp(2),dp(2),dp(2),dp(2));row.addView(v,p);
        v.setOnClickListener(w->{if(prefs().getBoolean("haptic",true))w.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);if(prefs().getBoolean("sound",false))w.playSoundEffect(android.view.SoundEffectConstants.CLICK);press.run();});return v;
    }
    private LinearLayout row(boolean toolbar){LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER);if(toolbar)r.setTag("toolbar");panel.addView(r,new LinearLayout.LayoutParams(-1,-2));return r;}
    private void gap(LinearLayout r,float weight){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,1,weight);p.setMargins(dp(2),0,dp(2),0);r.addView(new View(this),p);}
    private void settings(){cancelVoice();Intent i=new Intent(this,SetupActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);try{startActivity(i);}catch(Exception ignored){message("Откройте Pixel Keys из меню приложений.");}}
    private void render(){
        if(panel==null)return;palette();panel.setBackgroundColor(background);panel.removeAllViews();
        LinearLayout top=row(true);
        key("☺","Эмодзи",1,specialColor,top,()->{cancelVoice();emoji=!emoji;symbols=false;render();});
        if(!privateEditor)key("▣","Буфер и редактирование",1,specialColor,top,()->{cancelVoice();toolsOpen=!toolsOpen;render();});
        key("⚙","Настройки",1,specialColor,top,this::settings);
        key("◐","Сменить тему",1,specialColor,top,()->{cancelVoice();int theme=(prefs().getInt("theme",4)+1)%5;prefs().edit().putInt("theme",theme).apply();render();});
        key("↔","Разделить клавиатуру",1,specialColor,top,()->{cancelVoice();split=!split;prefs().edit().putBoolean("split",split).apply();render();});
        key("123","Цифровой ряд",1,specialColor,top,()->{cancelVoice();numberRow=!numberRow;prefs().edit().putBoolean("numberRow",numberRow).apply();render();});
        mic=key(listening?"■":"🎙","Голосовой ввод",1,accentColor,top,()->{if(listening)stopVoice();else startVoice();});mic.setEnabled(!privateEditor);mic.setAlpha(privateEditor?.45f:1f);
        status=new TextView(this);status.setTextColor(textColor);status.setTextSize(13);status.setGravity(Gravity.CENTER);status.setPadding(0,dp(3),0,dp(3));status.setVisibility(listening?View.VISIBLE:View.GONE);if(listening)status.setText("Говорите…");panel.addView(status);
        if(toolsOpen&&!privateEditor){
            LinearLayout edit=row(true);key("Выделить","Выделить всё",1,specialColor,edit,()->contextAction(android.R.id.selectAll));
            key("Копировать","Копировать",1,specialColor,edit,()->contextAction(android.R.id.copy));
            key("Вставить","Вставить",1,specialColor,edit,()->contextAction(android.R.id.paste));
            key("←","Курсор влево",.7f,specialColor,edit,()->cursor(KeyEvent.KEYCODE_DPAD_LEFT));
            key("→","Курсор вправо",.7f,specialColor,edit,()->cursor(KeyEvent.KEYCODE_DPAD_RIGHT));
        }
        boolean divided=split&&getResources().getConfiguration().screenWidthDp>=600;
        if(numberRow&&!symbols&&!emoji){LinearLayout n=row(true);String[] nums="1 2 3 4 5 6 7 8 9 0".split(" ");for(int j=0;j<nums.length;j++){if(divided&&j==5){gap(n,1);gap(n,1);}String digit=nums[j];key(digit,digit,1,keyColor,n,()->commit(digit));}gap(n,1);gap(n,1);}
        String[][] rows=symbols||emoji?KeyModel.rows(ru,symbols,emoji):KeyModel.tabletRows(ru);
        for(int i=0;i<rows.length;i++){
            LinearLayout r=row(false);String[] line=rows[i];int count=0;
            if(i==2&&!symbols&&!emoji){key(upper?"⇧":"↑","Заглавные буквы",1,specialColor,r,()->{cancelVoice();upper=!upper;render();});count++;}
            for(int j=0;j<line.length;j++){
                if(divided&&j==line.length/2){gap(r,1);gap(r,1);}
                String lower=line[j];String value=KeyModel.label(lower,upper&&!emoji&&!symbols);
                TextView v=key(value,value,1,keyColor,r,()->commit(value));count++;
                if(!symbols&&!emoji&&prefs().getBoolean("longPress",true)){
                    String alt=ru&&lower.equals("е")?"ё":ru&&lower.equals("ь")?"ъ":i==0&&j<10?String.valueOf((j+1)%10):null;
                    if(alt!=null){String alternative=KeyModel.label(alt,upper);v.setOnLongClickListener(w->{commit(alternative);return true;});}
                }
            }
            if(i==0){key("⌫","Удалить",1,specialColor,r,this::backspace);count++;}
            if(i==1){key("↵","Ввод",1,accentColor,r,this::enter);count++;}
            if(i==2&&!symbols&&!emoji){key("!","!",1,keyColor,r,()->commit("!"));key("?","?",1,keyColor,r,()->commit("?"));count+=2;}
            while(count<12){gap(r,1);count++;}
        }
        LinearLayout bottom=row(false);
        key(symbols||emoji?"АБВ":"?123","Символы или буквы",1,specialColor,bottom,()->{cancelVoice();symbols=!(symbols||emoji);emoji=false;render();});
        key(",",",",1,keyColor,bottom,()->commit(","));
        TextView lang=key("🌐","Переключить язык",1,specialColor,bottom,()->{cancelVoice();ru=!ru;prefs().edit().putBoolean("ru",ru).apply();symbols=false;emoji=false;render();});
        lang.setOnLongClickListener(v->{cancelVoice();getSystemService(InputMethodManager.class).showInputMethodPicker();return true;});
        key(ru?"Русский":"English","Пробел",6,keyColor,bottom,()->commit(" "));
        key("☺","Эмодзи и символы",1,specialColor,bottom,()->{cancelVoice();emoji=!emoji;symbols=false;render();});
        key(".",".",1,keyColor,bottom,()->commit("."));
        key("↵","Новая строка",1,accentColor,bottom,this::enter);
    }
    private void commit(String s){
        cancelVoice();InputConnection c=getCurrentInputConnection();
        if(c!=null){c.commitText(s,1);if(!privateEditor&&prefs().getBoolean("autoSpace",false)&&(s.equals("!")||s.equals("?")))c.commitText(" ",1);}
        if(!symbols&&!emoji){boolean next=shouldAutoCap();if(next!=upper){upper=next;render();}}
    }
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
    private void startVoice(){ startVoice(false); }
    private void startVoice(boolean forceSystem){
        if(!visible||privateEditor||getCurrentInputConnection()==null)return;
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){message("Откройте настройки Pixel Keys и разрешите микрофон.");return;}
        cancelVoice();
        int mode=prefs().getInt("voiceMode",prefs().getBoolean("networkVoice",false)?2:0);
        boolean local=!forceSystem&&mode!=1&&Build.VERSION.SDK_INT>=31&&SpeechRecognizer.isOnDeviceRecognitionAvailable(this);
        boolean allowNetwork=mode==1||mode==2;
        voiceLocal=local;voiceFallback=mode==2&&!forceSystem;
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
                public void onError(int e){if(!valid())return;
                    boolean fallback=voiceLocal&&voiceFallback&&(e==SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED||e==SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE||e==SpeechRecognizer.ERROR_CLIENT||e==SpeechRecognizer.ERROR_SERVER||e==SpeechRecognizer.ERROR_RECOGNIZER_BUSY||e==SpeechRecognizer.ERROR_AUDIO);
                    cancelVoice();if(fallback){int next=generation;handler.postDelayed(()->{if(next==generation&&visible&&!privateEditor)startVoice(true);},250);return;}message(e==SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS?"Нет разрешения на микрофон.":e==SpeechRecognizer.ERROR_NO_MATCH?"Речь не распознана.":e==SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED||e==SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE?"Язык распознавания недоступен. Проверьте языковой пакет.":"Ошибка распознавания: "+e);}
                public void onResults(Bundle b){if(!valid())return;ArrayList<String> results=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);String text=results==null||results.isEmpty()?null:results.get(0);InputConnection c=getCurrentInputConnection();cancelVoice();if(text!=null&&!text.isBlank()&&c!=null)c.commitText(text,1);else message("Речь не распознана.");}
            });
            Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE,prefs().getInt("voiceLanguage",0)==1?"ru-RU":prefs().getInt("voiceLanguage",0)==2?"en-US":ru?"ru-RU":"en-US").putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
            if(local)i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
            listening=true;voiceState("Подготовка микрофона…");speech.startListening(i);
            voiceTimeout=()->{if(token==generation&&listening){cancelVoice();message("Время диктовки истекло.");}};handler.postDelayed(voiceTimeout,60000);
        }catch(Exception e){boolean fallback=voiceLocal&&voiceFallback;cancelVoice();if(fallback){int next=generation;handler.postDelayed(()->{if(next==generation&&visible&&!privateEditor)startVoice(true);},250);}else message("Не удалось запустить голосовой ввод. Проверьте системную службу речи.");}
    }
}
