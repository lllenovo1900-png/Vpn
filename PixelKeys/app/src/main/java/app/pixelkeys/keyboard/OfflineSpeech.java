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
    private WhisperEngine whisper;
    private String modelLanguage="";
    private boolean autoEnd(){return app.getSharedPreferences("keys",Context.MODE_PRIVATE).getBoolean("voiceAutoEnd",true);}
    private void reportTiming(long start,long duration,String engine){app.getSharedPreferences("voice_diagnostics",Context.MODE_PRIVATE).edit().putString("engine",engine).putLong("decodeMs",duration).putLong("readyMs",start).apply();}
    static final class Session {
        volatile boolean stop, cancel;
        volatile WhisperEngine decoder;
        void stop(){stop=true;}
        void cancel(){cancel=true;stop=true;WhisperEngine d=decoder;if(d!=null)d.cancel();}
    }
    OfflineSpeech(Context context){app=context.getApplicationContext();}
    Session start(String language,Callback cb){
        Session session=new Session();
        boolean highQuality=app.getSharedPreferences("keys",Context.MODE_PRIVATE).getInt("voiceEngineV2",1)==0;
        worker.execute(()->{if(highQuality)recognizeWhisper(session,language,cb);else recognize(session,language,cb);});
        return session;
    }
    void close(){worker.execute(()->{if(model!=null){model.close();model=null;}if(whisper!=null){whisper.close();whisper=null;}});worker.shutdown();}
    private static void remove(File f) throws IOException {
        if(f.isDirectory()){File[] children=f.listFiles();if(children!=null)for(File c:children)remove(c);}
        if(f.exists()&&!f.delete())throw new IOException("Cannot remove incomplete model");
    }
    static synchronized File unpack(Context app,String lang) throws IOException {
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
        String stage="модель";long requested=SystemClock.elapsedRealtime();
        try{
            if(s.stop){post(s,()->cb.result(""));return;}
            if(whisper!=null){whisper.close();whisper=null;}
            post(s,()->cb.status("Подготовка офлайн-модели…"));
            if(model==null||!modelLanguage.equals(lang)){
                if(model!=null){model.close();model=null;}
                model=new Model(unpack(app,lang).getAbsolutePath());modelLanguage=lang;
            }
            if(s.stop){post(s,()->cb.result(""));return;}
            stage="микрофон";
            audio=openAudio(app);
            StringBuilder result=new StringBuilder();short[] samples=new short[1600];long started=SystemClock.elapsedRealtime(),lastUpdate=0,lastRead=started;
            boolean signal=false;VoiceTiming endpoint=new VoiceTiming();long lastCheck=0;boolean finishOnPause=autoEnd();long readyMs=0;
            try(Recognizer rec=new Recognizer(model,16000.0f)){
                if(s.stop){post(s,()->cb.result(""));return;}
                started=SystemClock.elapsedRealtime();lastRead=started;readyMs=started-requested;
                if(audio.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("Не удалось включить микрофон");
                post(s,()->cb.status("Говорите… Нажмите ■ для завершения"));
                while(!s.stop&&SystemClock.elapsedRealtime()-started<120000){
                    int n=audio.read(samples,0,samples.length,AudioRecord.READ_NON_BLOCKING);
                    if(n<0)throw new IOException("Ошибка записи: "+n);
                    long now=SystemClock.elapsedRealtime();
                    if(n==0){if(now-lastRead>4000)throw new IOException("Микрофон не выдаёт аудио");Thread.sleep(10);continue;}
                    lastRead=now;
                    if(android.os.Build.VERSION.SDK_INT>=29&&now-lastCheck>=750){
                        lastCheck=now;android.media.AudioRecordingConfiguration cfg=audio.getActiveRecordingConfiguration();
                        if(cfg!=null&&cfg.isClientSilenced())throw new IOException("Android заглушил микрофон. Попробуйте отдельное окно диктовки.");
                    }
                    int peak=0;for(int j=0;j<n;j++)peak=Math.max(peak,Math.abs((int)samples[j]));
                    if(peak>32)signal=true;
                    if(!signal&&now-started>8000)throw new IOException("Нет звукового сигнала. Проверьте системный переключатель микрофона или попробуйте отдельное окно диктовки.");
                    boolean end=endpoint.update(peak,now);
                    if(rec.acceptWaveForm(samples,n))append(result,new JSONObject(rec.getResult()).optString("text"));
                    else if(SystemClock.elapsedRealtime()-lastUpdate>250){
                        lastUpdate=SystemClock.elapsedRealtime();
                        String preview=new JSONObject(rec.getPartialResult()).optString("partial");
                        String meter=" · "+Math.min(100,peak*100/6000)+"%";
                        String display=result.length()==0?preview:result.toString()+(preview.isEmpty()?"":" "+preview);
                        post(s,()->cb.status(display.isEmpty()?"Говорите…"+meter:display));
                    }
                    if(finishOnPause&&end)break;
                }
                long decoding=SystemClock.elapsedRealtime();
                if(!s.cancel){append(result,new JSONObject(rec.getFinalResult()).optString("text"));reportTiming(readyMs,SystemClock.elapsedRealtime()-decoding,"Vosk");}
            }
            String text=result.toString();
            post(s,()->cb.result(text));
        }catch(Exception|LinkageError ex){
            String detail=stage+": "+(ex instanceof SecurityException?"нет доступа к микрофону":ex instanceof LinkageError?"голосовой модуль несовместим с устройством":ex instanceof IOException?ex.getMessage():ex.getClass().getSimpleName());
            post(s,()->cb.error("Офлайн-диктовка: "+detail));
        }
        finally{if(audio!=null){try{audio.stop();}catch(Exception ignored){}audio.release();}}
    }
    private void recognizeWhisper(Session s,String lang,Callback cb){
        AudioRecord audio=null;long requested=SystemClock.elapsedRealtime();
        try{
            if(s.stop){post(s,()->cb.result(""));return;}
            if(model!=null){model.close();model=null;modelLanguage="";}
            post(s,()->cb.status("Загрузка Whisper…"));
            if(whisper==null)whisper=new WhisperEngine(app);
            if(s.stop){post(s,()->cb.result(""));return;}
            audio=openAudio(app);
            short[] captured=new short[16000*VoiceTiming.MAX_SECONDS],buffer=new short[1600];int count=0;
            long started=SystemClock.elapsedRealtime(),lastRead=started,lastUpdate=0,lastCheck=0;
            long readyMs=started-requested;VoiceTiming endpoint=new VoiceTiming();boolean finishOnPause=autoEnd();
            boolean signal=false;
            post(s,()->cb.status("Говорите… Нажмите ■ для распознавания"));
            while(!s.stop&&count<captured.length&&SystemClock.elapsedRealtime()-started<VoiceTiming.MAX_SECONDS*1000L){
                int n=audio.read(buffer,0,Math.min(buffer.length,captured.length-count),AudioRecord.READ_NON_BLOCKING);
                long now=SystemClock.elapsedRealtime();
                if(n<0)throw new IOException("Ошибка записи: "+n);
                if(n==0){if(now-lastRead>4000)throw new IOException("Микрофон не выдаёт аудио");Thread.sleep(10);continue;}
                lastRead=now;
                if(android.os.Build.VERSION.SDK_INT>=29&&now-lastCheck>=750){lastCheck=now;android.media.AudioRecordingConfiguration cfg=audio.getActiveRecordingConfiguration();if(cfg!=null&&cfg.isClientSilenced())throw new IOException("Android заглушил микрофон. Попробуйте отдельное окно диктовки.");}
                int peak=0;for(int i=0;i<n;i++)peak=Math.max(peak,Math.abs((int)buffer[i]));
                if(peak>32)signal=true;
                if(!signal&&now-started>8000)throw new IOException("Нет звукового сигнала");
                System.arraycopy(buffer,0,captured,count,n);count+=n;
                boolean end=endpoint.update(peak,now);
                if(now-lastUpdate>250){lastUpdate=now;String info="Запись · "+(count/16000)+" с · "+Math.min(100,peak*100/6000)+"%";post(s,()->cb.status(info));}
                if(finishOnPause&&end)break;
            }
            audio.stop();audio.release();audio=null;
            if(s.cancel)return;
            if(!signal||count<3200){post(s,()->cb.result(""));return;}
            post(s,()->cb.status("Whisper распознаёт речь…"));
            s.decoder=whisper;
            if(s.cancel){s.decoder=null;return;}
            long decoding=SystemClock.elapsedRealtime();
            String result=whisper.recognize(VoiceTiming.trim(captured,count),lang);
            if(!s.cancel)reportTiming(readyMs,SystemClock.elapsedRealtime()-decoding,"Whisper");
            s.decoder=null;
            post(s,()->cb.result(result));
        }catch(Exception|LinkageError e){
            String detail=e instanceof SecurityException?"нет доступа к микрофону":e instanceof IOException?e.getMessage():e instanceof LinkageError?"нативная библиотека недоступна":e.getClass().getSimpleName();
            post(s,()->cb.error("Whisper: "+detail+". В настройках доступен быстрый режим Vosk."));
        }finally{s.decoder=null;if(audio!=null){try{audio.stop();}catch(Exception ignored){}audio.release();}}
    }
    private static AudioRecord openAudio(Context app) throws IOException {
        android.media.AudioManager manager=app.getSystemService(android.media.AudioManager.class);
        if(manager!=null&&manager.isMicrophoneMute())throw new IOException("Микрофон отключён в системе");
        int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
        if(min<=0)throw new IOException("Микрофон не поддерживает 16 кГц");
        for(int source:new int[]{MediaRecorder.AudioSource.MIC,MediaRecorder.AudioSource.VOICE_RECOGNITION}){
            AudioRecord candidate=null;boolean success=false;
            try{
                candidate=new AudioRecord.Builder().setAudioSource(source)
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(16000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
                    .setBufferSizeInBytes(Math.max(min*2,16000)).build();
                if(candidate.getState()!=AudioRecord.STATE_INITIALIZED)continue;
                if(manager!=null){
                    for(android.media.AudioDeviceInfo device:manager.getDevices(android.media.AudioManager.GET_DEVICES_INPUTS))
                        if(device.getType()==android.media.AudioDeviceInfo.TYPE_BUILTIN_MIC){candidate.setPreferredDevice(device);break;}
                }
                candidate.startRecording();
                if(candidate.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING){success=true;return candidate;}
            }catch(SecurityException ex){throw ex;}catch(IllegalArgumentException|IllegalStateException|UnsupportedOperationException ex){}
            finally{if(!success&&candidate!=null){try{candidate.stop();}catch(Exception ignored){}candidate.release();}}
        }
        throw new IOException("Не удалось открыть встроенный микрофон");
    }
    private static void append(StringBuilder out,String text){if(!text.isBlank()){if(out.length()>0)out.append(' ');out.append(text.trim());}}
}
