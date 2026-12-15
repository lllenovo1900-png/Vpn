package app.pixelkeys.keyboard;
import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;

final class WhisperEngine implements AutoCloseable {
    private static final String ASSET="voice/whisper-base-q5_1.bin";
    private long handle;
    private static final class NativeLoader {static {System.loadLibrary("pixelwhisper");} static void load(){}}
    static synchronized File extract(Context c) throws IOException {
        File dir=new File(c.getNoBackupFilesDir(),"whisper-v1");
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("model directory");
        File target=new File(dir,"base-q5_1.bin"),partial=new File(dir,"base.partial");
        long length;
        try(android.content.res.AssetFileDescriptor afd=c.getAssets().openFd(ASSET)){length=afd.getLength();}
        if(length<40_000_000L||length>150_000_000L)throw new IOException("model size");
        if(target.isFile()&&target.length()==length)return target;
        if(target.exists()&&!target.delete())throw new IOException("model cache");
        try(InputStream in=c.getAssets().open(ASSET);OutputStream out=new BufferedOutputStream(new FileOutputStream(partial))){
            byte[] buf=new byte[65536];int n;long total=0;
            while((n=in.read(buf))!=-1){total+=n;if(total>length)throw new IOException("model length");out.write(buf,0,n);}
            if(total!=length)throw new IOException("model incomplete");
        }
        if(!partial.renameTo(target))throw new IOException("model install");
        return target;
    }
    WhisperEngine(Context c)throws IOException {
        NativeLoader.load();handle=open(extract(c).getAbsolutePath());if(handle==0)throw new IOException("Whisper model load failed");
    }
    String recognize(short[] audio,String lang) throws IOException {
        long ptr;
        synchronized(this){ptr=handle;if(ptr==0)throw new IOException("model closed");reset(ptr);}
        byte[] bytes=decode(ptr,audio,lang,Math.max(1,Math.min(4,Runtime.getRuntime().availableProcessors()-1)));
        if(bytes==null)throw new IOException("Whisper decoding cancelled or failed");
        return new String(bytes,StandardCharsets.UTF_8).trim();
    }
    synchronized void cancel(){if(handle!=0)abort(handle);}
    // Owner closes only on its single worker, after decoding ends.
    @Override public synchronized void close(){if(handle!=0){release(handle);handle=0;}}
    private static native long open(String path);
    private static native byte[] decode(long ptr,short[] pcm,String lang,int threads);
    private static native void reset(long ptr);
    private static native void abort(long ptr);
    private static native void release(long ptr);
}
