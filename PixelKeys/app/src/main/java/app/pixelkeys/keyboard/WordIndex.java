package app.pixelkeys.keyboard;

import java.io.*;
import java.util.*;

final class WordIndex {
    static final class Entry {
        final String word; final int rank;
        Entry(String w,int r){word=w;rank=r;}
    }
    private final Entry[] entries;
    WordIndex(Reader source) throws IOException {
        ArrayList<Entry> list=new ArrayList<>();
        try(BufferedReader r=new BufferedReader(source)){
            String line;int rank=0;
            while((line=r.readLine())!=null&&rank<50000){
                String word=line.split(" ",2)[0].toLowerCase(Locale.ROOT);
                if(word.length()>=2&&word.length()<=32&&word.codePoints().allMatch(Character::isLetter))list.add(new Entry(word,rank));
                rank++;
            }
        }
        list.sort(Comparator.comparing(e->e.word));entries=list.toArray(new Entry[0]);
    }
    String[] suggest(String prefix){
        String p=prefix.toLowerCase(Locale.ROOT);
        if(p.isEmpty()||p.length()>32)return new String[0];
        int lo=0,hi=entries.length;
        while(lo<hi){int m=(lo+hi)>>>1;if(entries[m].word.compareTo(p)<0)lo=m+1;else hi=m;}
        Entry[] top=new Entry[3];
        for(int i=lo;i<entries.length&&entries[i].word.startsWith(p);i++){
            Entry e=entries[i];if(e.word.equals(p))continue;
            for(int j=0;j<top.length;j++){
                if(top[j]==null||e.rank<top[j].rank){
                    for(int k=top.length-1;k>j;k--)top[k]=top[k-1];top[j]=e;break;
                }
            }
        }
        ArrayList<String> result=new ArrayList<>();
        for(Entry e:top)if(e!=null&&!result.contains(e.word))result.add(Character.isUpperCase(prefix.charAt(0))?Character.toUpperCase(e.word.charAt(0))+e.word.substring(1):e.word);
        return result.toArray(new String[0]);
    }
    static String prefix(CharSequence before){
        if(before==null)return "";
        int end=before.length(),start=end;
        while(start>0&&Character.isLetter(before.charAt(start-1))&&end-start<33)start--;
        return end-start>32?"":before.subSequence(start,end).toString();
    }
}
