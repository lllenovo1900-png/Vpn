package app.pixelkeys.keyboard;

import android.content.Context;
import android.media.AudioRecord;
import android.media.AudioFormat;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.json.JSONObject;
import java.io.*;
import java.util.concurrent.*;
import java.util.zip.*;

/** No system speech provider, no network, no persistent recordings. */
final class OfflineSpeech {
    interface Callback { void status(String text); void result(String text); void error(String text); }
    private final Context app;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Model model;
    private String modelLanguage="";
    static final class Session {
        volatile boolean stop, cancel;
        void stop(){stop=true;}
        void cancel(){cancel=true;stop=true;}
    }
    OfflineSpeech(Context context){app=context.getApplicationContext();}
    Session start(String language,Callback cb){
        Session session=new Session();
        worker.execute(()->recognize(session,language,cb));
        return session;
    }
    void close(){worker.execute(()->{if(model!=null){model.close();model=null;}});worker.shutdown();}
    private static void remove(File f) throws IOException {
        if(f.isDirectory()){File[] children=f.listFiles();if(children!=null)for(File c:children)remove(c);}
        if(f.exists()&&!f.delete())throw new IOException("Cannot remove incomplete model");
    }
    static File unpack(Context app,String lang) throws IOException {
        if(!lang.equals("ru")&&!lang.equals("en"))throw new IOException("Invalid language");
        File root=new File(app.getNoBackupFilesDir(),"speech-v1-"+lang);
        File ready=new File(root,".complete");
        String expected=lang.equals("ru")?"vosk-model-small-ru-0.22":"vosk-model-small-en-us-0.15";
        File target=new File(root,expected);
        if(ready.isFile()&&new File(target,"am/final.mdl").isFile())return target;
        if(root.exists())remove(root);
        if(!root.mkdirs())throw new IOException("Cannot create model directory");
        long total=0;int entries=0;
        try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(app.getAssets().open("voice/"+lang+".zip")))){
            ZipEntry e;byte[] buf=new byte[65536];String prefix=root.getCanonicalPath()+File.separator;
            while((e=zip.getNextEntry())!=null){
                if(++entries>2000)throw new IOException("Too many model entries");
                File dest=new File(root,e.getName());
                if(!dest.getCanonicalPath().startsWith(prefix))throw new IOException("Invalid model path");
                if(e.isDirectory()){if(!dest.isDirectory()&&!dest.mkdirs())throw new IOException("Directory");}
                else{
                    File parent=dest.getParentFile();
                    if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("Directory");
                    try(OutputStream out=new BufferedOutputStream(new FileOutputStream(dest))){
                        int n;while((n=zip.read(buf))!=-1){total+=n;if(total>250_000_000L)throw new IOException("Model too large");out.write(buf,0,n);}
                    }
                }
                zip.closeEntry();
            }
        }
        if(!new File(target,"am/final.mdl").isFile())throw new IOException("Missing model");
        if(!ready.createNewFile())throw new IOException("Model marker");
        return target;
    }
    private void post(Session s,Runnable r){main.post(()->{if(!s.cancel)r.run();});}
    private void recognize(Session s,String lang,Callback cb){
        AudioRecord audio=null;
        try{
            if(s.stop)return;
            post(s,()->cb.status("Подготовка офлайн-модели…"));
            if(model==null||!modelLanguage.equals(lang)){
                if(model!=null){model.close();model=null;}
                model=new Model(unpack(app,lang).getAbsolutePath());modelLanguage=lang;
            }
            if(s.stop){post(s,()->cb.result(""));return;}
            int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0)throw new IOException("Микрофон не поддерживает 16 кГц");
            audio=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min*2,6400));
            if(audio.getState()!=AudioRecord.STATE_INITIALIZED)throw new IOException("Микрофон недоступен");
            StringBuilder result=new StringBuilder();short[] samples=new short[1600];long started=SystemClock.elapsedRealtime(),lastUpdate=0;
            try(Recognizer rec=new Recognizer(model,16000.0f)){
                if(s.stop){post(s,()->cb.result(""));return;}
                audio.startRecording();
                if(audio.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("Не удалось включить микрофон");
                post(s,()->cb.status("Говорите… Нажмите ■ для завершения"));
                while(!s.stop&&SystemClock.elapsedRealtime()-started<120000){
                    int n=audio.read(samples,0,samples.length,AudioRecord.READ_NON_BLOCKING);
                    if(n<0)throw new IOException("Ошибка записи: "+n);
                    if(n==0){Thread.sleep(15);continue;}
                    if(rec.acceptWaveForm(samples,n))append(result,new JSONObject(rec.getResult()).optString("text"));
                    else if(SystemClock.elapsedRealtime()-lastUpdate>250){
                        lastUpdate=SystemClock.elapsedRealtime();
                        String preview=new JSONObject(rec.getPartialResult()).optString("partial");
                        post(s,()->cb.status(preview.isEmpty()?"Говорите…":preview));
                    }
                }
                if(!s.cancel)append(result,new JSONObject(rec.getFinalResult()).optString("text"));
            }
            String text=result.toString();
            post(s,()->cb.result(text));
        }catch(Exception|LinkageError ex){post(s,()->cb.error("Офлайн-диктовка: "+(ex instanceof SecurityException?"нет доступа к микрофону":ex instanceof LinkageError?"голосовой модуль несовместим с устройством":ex instanceof IOException?ex.getMessage():"не удалось запустить модель")));}
        finally{if(audio!=null){try{audio.stop();}catch(Exception ignored){}audio.release();}}
    }
    private static void append(StringBuilder out,String text){if(!text.isBlank()){if(out.length()>0)out.append(' ');out.append(text.trim());}}
}
