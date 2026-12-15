package app.pixelkeys.keyboard;
import android.app.Instrumentation;
import android.app.Activity;
import android.os.Bundle;
import java.io.*;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.json.JSONObject;

/** Runs native Vosk on Android with a synthetic PCM fixture, not the physical microphone. */
public final class VoiceEngineTest extends Instrumentation {
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Bundle report=new Bundle();
        try{
            for(String lang:new String[]{"en","ru"}){
                try(Model model=new Model(OfflineSpeech.unpack(getTargetContext(),lang).getAbsolutePath());
                    Recognizer rec=new Recognizer(model,16000f);
                    InputStream input=getContext().getAssets().open(lang+".pcm")){
                    byte[] pcm=new byte[3200];int n;StringBuilder text=new StringBuilder();
                    while((n=input.read(pcm))!=-1)if(rec.acceptWaveForm(pcm,n))text.append(new JSONObject(rec.getResult()).optString("text")).append(' ');
                    text.append(new JSONObject(rec.getFinalResult()).optString("text"));
                    if(text.toString().trim().isEmpty())throw new AssertionError(lang+" recognizer returned no words");
                    report.putString(lang,text.toString().trim());
                }
            }
            try(WhisperEngine engine=new WhisperEngine(getTargetContext())){
                for(String lang:new String[]{"en","ru"}){
                    try(InputStream input=getContext().getAssets().open(lang+".pcm")){
                        byte[] bytes=input.readAllBytes();
                        short[] pcm=new short[bytes.length/2];
                        java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
                        long t=android.os.SystemClock.elapsedRealtime();
                        String text=engine.recognize(pcm,lang);
                        report.putLong("whisper_ms_"+lang,android.os.SystemClock.elapsedRealtime()-t);
                        if(text.isBlank())throw new AssertionError("Whisper "+lang+" returned no words");
                        report.putString("whisper_"+lang,text);
                    }
                }
            }
            report.putString("stream","\nPASS: Vosk and Whisper decoded both synthetic speech fixtures\n");
            finish(Activity.RESULT_OK,report);
        }catch(Throwable error){report.putString("stream","\nFAIL: "+error+"\n");finish(Activity.RESULT_CANCELED,report);}
    }
}
