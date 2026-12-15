#!/usr/bin/env python3
"""Apply Pixel Keys skin and bundled offline voice to the pinned HeliBoard source."""
from pathlib import Path
import sys,shutil,re
root=Path(sys.argv[1]).resolve()
ours=Path(__file__).resolve().parents[1]
def patch(rel, pairs):
    p=root/rel
    s=p.read_text()
    for a,b in pairs:
        if s.count(a)!=1: raise RuntimeError(f"{rel}: expected unique anchor {a[:80]}")
        s=s.replace(a,b)
    p.write_text(s)
java="app/src/main/java/helium314/keyboard/latin/"
res="app/src/main/res/values/"
patch("app/build.gradle.kts",[
 ('applicationId = "helium314.keyboard"','applicationId = "app.pixelkeys.keyboard.core"'),
 ('minSdk = 21','minSdk = 26'),
 ('versionCode = 4201','versionCode = 7'),
 ('versionName = "4.2"','versionName = "4.0.0-beta.2"'),
 ('listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")','listOf("arm64-v8a", "x86_64")'),
 ('applicationIdSuffix = ".debug"','// Pixel Keys package is fixed') if False else ('    // androidx','    implementation("com.alphacephei:vosk-android:0.3.75")\n    // androidx'),
 ('output.outputFileName = "HeliBoard_','output.outputFileName = "PixelKeys_')
])
# Vosk uses JNA reflection/native bindings. Its desktop window helper is not used on Android.
# Preserve native bindings and suppress desktop-only AWT references, which are absent from Android.
with (root/"app/proguard-rules.pro").open("a") as rules:
    rules.write("\n# Pixel Keys offline speech / JNA Android\n-dontwarn java.awt.**\n-keep class com.sun.jna.** { *; }\n-keep class org.vosk.** { *; }\n")
# Keep debug signing and optimization but use a fixed, distinct package id.
g=root/"app/build.gradle.kts";g.write_text(g.read_text().replace('applicationIdSuffix = ".debug"',''))
patch(res+"donottranslate.xml",[
 ('name="english_ime_name" translatable="false">HeliBoard<','name="english_ime_name" translatable="false">Pixel Keys<'),
 ('100% FOSS keyboard, based on AOSP.','Pixel Keys · based on HeliBoard / AOSP.')
])
patch(res+"colors.xml",[
 ('#E8EAED','#E9EEF8'),('#FFFFFF</color>\n    <color name="key_background_functional_lxx_light_border">#CCCED5','#FBFCFF</color>\n    <color name="key_background_functional_lxx_light_border">#D5E0F0'),
 ('#0d0d0d','#14171D'),('#4d4d4d','#303238'),('#1f1f1f','#23262D')
])
patch(java+"settings/Defaults.kt",[
 ('const val PREF_THEME_STYLE = KeyboardTheme.STYLE_MATERIAL','const val PREF_THEME_STYLE = KeyboardTheme.STYLE_ROUNDED'),
 ('const val PREF_THEME_KEY_BORDERS = false','const val PREF_THEME_KEY_BORDERS = true')
])
patch("app/src/main/java/helium314/keyboard/keyboard/KeyboardTheme.kt",[
 ('"#263238".toColorInt()','"#14171D".toColorInt()'),
 ('"#364248".toColorInt(),\n                    "#2d393f".toColorInt(),\n                    "#364248".toColorInt()','"#303238".toColorInt(),\n                    "#23262D".toColorInt(),\n                    "#303238".toColorInt()')
])
patch("app/src/main/AndroidManifest.xml",[
 ('    <uses-permission android:name="android.permission.VIBRATE" />','    <uses-permission android:name="android.permission.VIBRATE" />\n    <uses-permission android:name="android.permission.RECORD_AUDIO" />\n    <uses-feature android:name="android.hardware.microphone" android:required="false" />'),
 ('android:allowBackup="true"','android:allowBackup="false"'),
 ('        <!-- Activities -->','        <!-- Activities -->\n        <activity android:name="helium314.keyboard.latin.PixelVoicePermissionActivity" android:exported="false" android:directBootAware="false" />')
])
patch(java+"utils/ToolbarUtils.kt",[
 ('val defaultPinnedToolbarPref = entries.filterNot { it == CLOSE_HISTORY }.joinToString(Separators.ENTRY) {\n    it.name + Separators.KV + false','val defaultPinnedToolbarPref = entries.filterNot { it == CLOSE_HISTORY }.joinToString(Separators.ENTRY) {\n    it.name + Separators.KV + (it == VOICE)')
])
patch(java+"InputAttributes.java",[
 ('|| !RichInputMethodManager.getInstance().isShortcutImeReady();','|| (editorInfo.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0;')
])
patch(java+"LatinIME.java",[
 ('        if (KeyCode.VOICE_INPUT == event.getKeyCode()) {\n            mRichImm.switchToShortcutIme(this);\n        }','        if (KeyCode.VOICE_INPUT == event.getKeyCode()) {\n            pixelToggleVoice();\n            return;\n        }\n        pixelCancelVoice();'),
 ('public void onStartInput(final EditorInfo editorInfo, final boolean restarting) {\n        mHandler.onStartInput','public void onStartInput(final EditorInfo editorInfo, final boolean restarting) {\n        pixelCancelVoice();\n        mHandler.onStartInput'),
 ('public void onFinishInputView(final boolean finishingInput) {\n        StatsUtils','public void onFinishInputView(final boolean finishingInput) {\n        pixelCancelVoice();\n        StatsUtils'),
 ('public void onFinishInput() {\n        mHandler.onFinishInput','public void onFinishInput() {\n        pixelCancelVoice();\n        mHandler.onFinishInput'),
 ('public void onWindowHidden() {\n        super.onWindowHidden();','public void onWindowHidden() {\n        pixelCancelVoice();\n        super.onWindowHidden();'),
 ('public void onDestroy() {\n        mClipboardHistoryManager','public void onDestroy() {\n        pixelCancelVoice();\n        if (pixelVoice != null) pixelVoice.close();\n        mClipboardHistoryManager'),
 ('    public void onTextInput(@Nullable String rawText) {','''    private OfflineSpeech pixelVoice;
    private OfflineSpeech.Session pixelSession;
    private int pixelVoiceGeneration;
    private void pixelCancelVoice() {
        ++pixelVoiceGeneration;
        if (pixelSession != null) { pixelSession.cancel(); pixelSession = null; }
    }
    private void pixelToast(String text) {
        android.widget.Toast.makeText(this,text,android.widget.Toast.LENGTH_SHORT).show();
    }
    private boolean pixelVoiceAllowed() {
        EditorInfo e=getCurrentInputEditorInfo();
        android.os.UserManager um=getSystemService(android.os.UserManager.class);
        if(um==null || !um.isUserUnlocked() || e==null || !isInputViewShown() || getCurrentInputConnection()==null) return false;
        int type=e.inputType, v=type & android.text.InputType.TYPE_MASK_VARIATION;
        return (type & android.text.InputType.TYPE_MASK_CLASS)==android.text.InputType.TYPE_CLASS_TEXT
            && v!=android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            && v!=android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            && v!=android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            && (e.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)==0;
    }
    private void pixelToggleVoice() {
        if (!pixelVoiceAllowed() || !mSettings.getCurrent().mShowsVoiceInputKey) return;
        if (pixelSession != null) { pixelSession.stop(); pixelToast("Распознавание…"); return; }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED) {
            try { startActivity(new Intent(this,PixelVoicePermissionActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (RuntimeException ex) { pixelToast("Разрешите микрофон в настройках Android для Pixel Keys"); }
            return;
        }
        if (pixelVoice==null) pixelVoice=new OfflineSpeech(this);
        final int token=++pixelVoiceGeneration;
        final Locale locale=mRichImm.getCurrentSubtypeLocale();
        final String language=locale!=null && "ru".equals(locale.getLanguage())?"ru":"en";
        pixelToast("Подготовка офлайн-диктовки…");
        pixelSession=pixelVoice.start(language,new OfflineSpeech.Callback(){
            private boolean valid(){return token==pixelVoiceGeneration && pixelVoiceAllowed() && pixelSession!=null;}
            public void status(String text){if(valid() && text.startsWith("Говорите… Нажмите"))pixelToast("Говорите… Нажмите микрофон для завершения");}
            public void result(String text){if(!valid())return;pixelSession=null;++pixelVoiceGeneration;if(!text.isBlank())onTextInput(text);else pixelToast("Речь не распознана");}
            public void error(String text){if(valid()){pixelSession=null;++pixelVoiceGeneration;pixelToast(text);}}
        });
    }

    public void onTextInput(@Nullable String rawText) {\n        pixelCancelVoice();''')
])
# Vosk streaming implementation from Pixel Keys 3.1.1, without the slower batch Whisper path.
source=ours/"app/src/main/java/app/pixelkeys/keyboard"
dest=root/java
s=(source/"OfflineSpeech.java").read_text().replace("package app.pixelkeys.keyboard;","package helium314.keyboard.latin;")
s=s.replace("    private WhisperEngine whisper;\n","").replace("        volatile WhisperEngine decoder;\n","")
s=s.replace("WhisperEngine d=decoder;if(d!=null)d.cancel();","")
s=re.sub(r'        boolean highQuality=.*?\n        worker.execute\(.*?\);\n', '        worker.execute(()->recognize(session,language,cb));\n', s)
s=s.replace("if(whisper!=null){whisper.close();whisper=null;}","")
s=s[:s.index("    private void recognizeWhisper(")]+s[s.index("    private static AudioRecord openAudio("):]
assert "WhisperEngine" not in s and "recognizeWhisper" not in s
# Keep public speech models in app-private storage. Dictation is disabled while locked.

(dest/"OfflineSpeech.java").write_text(s)
(dest/"VoiceTiming.java").write_text((source/"VoiceTiming.java").read_text().replace("package app.pixelkeys.keyboard;","package helium314.keyboard.latin;"))
(dest/"PixelVoicePermissionActivity.java").write_text("""package helium314.keyboard.latin;
public final class PixelVoicePermissionActivity extends android.app.Activity {
    @Override public void onCreate(android.os.Bundle b){
        super.onCreate(b);
        android.widget.TextView t=new android.widget.TextView(this);
        t.setText("Pixel Keys — разрешите микрофон для локальной диктовки. После этого снова нажмите микрофон на клавиатуре.");
        t.setPadding(32,64,32,32);t.setTextSize(20);setContentView(t);
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED)finish();
        else requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},1);
    }
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);finish();}
}
""")
# Reuse original Pixel Keys icon, replacing only the launcher icon references.
icon=root/"app/src/main/res/drawable/pixel_keys_logo.xml"
shutil.copyfile(ours/"app/src/main/res/drawable/ic_keys.xml",icon)
m=root/"app/src/main/AndroidManifest.xml"
m.write_text(m.read_text().replace("@mipmap/ic_launcher_round","@drawable/pixel_keys_logo").replace("@mipmap/ic_launcher","@drawable/pixel_keys_logo"))
print("Pixel Keys core patch applied")
