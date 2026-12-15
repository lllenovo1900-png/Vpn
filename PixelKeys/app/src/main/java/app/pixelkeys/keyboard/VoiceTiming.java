package app.pixelkeys.keyboard;

/** Audio-only endpoint detector; no text or recording is retained here. */
final class VoiceTiming {
    static final int RATE=16000;
    static final int MAX_SECONDS=30;
    private static final long PAUSE_MS=1800;
    private long first=-1,last=-1;
    private int voicedBlocks=0;
    boolean update(int peak,long now){
        if(peak>=220){if(first<0)first=now;last=now;voicedBlocks++;}
        return voicedBlocks>=3&&last-first>=200&&now-last>=PAUSE_MS;
    }
    boolean heardSpeech(){return voicedBlocks>=3;}
    static short[] trim(short[] pcm,int count){
        int n=Math.min(count,pcm.length);
        int start=0,end=n;
        // Keep 300 ms of context around audible blocks.
        int first=-1,last=-1;
        for(int i=0;i<n;i+=160){int peak=0;for(int j=i;j<Math.min(n,i+160);j++)peak=Math.max(peak,Math.abs((int)pcm[j]));
            if(peak>=100){if(first<0)first=i;last=Math.min(n,i+160);}}
        if(first>=0){start=Math.max(0,first-4800);end=Math.min(n,last+4800);}
        return java.util.Arrays.copyOfRange(pcm,start,end);
    }
}
