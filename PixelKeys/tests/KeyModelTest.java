package app.pixelkeys.keyboard;
public final class KeyModelTest {
    public static void main(String[] args) throws Exception {
        String ru=String.join("",KeyModel.rows(true,false,false)[0])+String.join("",KeyModel.rows(true,false,false)[1])+String.join("",KeyModel.rows(true,false,false)[2]);
        if(ru.length()!=33 || ru.chars().distinct().count()!=33)throw new AssertionError("Russian alphabet");
        String en=String.join("",KeyModel.rows(false,false,false)[0])+String.join("",KeyModel.rows(false,false,false)[1])+String.join("",KeyModel.rows(false,false,false)[2]);
        if(en.length()!=26 || en.chars().distinct().count()!=26)throw new AssertionError("English alphabet");
        if(!KeyModel.label("ё",true).equals("Ё"))throw new AssertionError("shift");
        for(int t:new int[]{0x81,0x91,0xe1,0x12})if(!KeyModel.privateField(t))throw new AssertionError("password type");
        if(KeyModel.privateField(1))throw new AssertionError("normal field");
        String[][] tablet=KeyModel.tabletRows(true);
        if(tablet[0].length+1!=12||tablet[1].length+1!=12||tablet[2].length+3!=12)throw new AssertionError("equal twelve-column grid");
        if(KeyModel.scale(50)!=75||KeyModel.scale(200)!=140||KeyModel.scale(115)!=115)throw new AssertionError("bounded scale");
        WordIndex words=new WordIndex(new java.io.StringReader("привет 100\nприветствие 50\nпривычка 20\nпока 10\n"));
        if(!java.util.Arrays.equals(words.suggest("Прив"),new String[]{"Привет","Приветствие","Привычка"}))throw new AssertionError("frequency-ranked prefix");
        if(!WordIndex.prefix("Добрый прив").equals("прив")||!WordIndex.prefix("слово ").isEmpty())throw new AssertionError("prefix boundaries");
        VoiceTiming timing=new VoiceTiming();
        if(timing.update(0,0)||timing.update(300,100)||timing.update(300,200)||timing.update(300,400)||timing.update(0,2100)||!timing.update(0,2200))throw new AssertionError("speech pause timing");
        short[] silence=new short[16000*3];
        java.util.Arrays.fill(silence,16000,24000,(short)500);
        short[] trimmed=VoiceTiming.trim(silence,silence.length);
        if(trimmed.length!=17600||trimmed[4800]!=500)throw new AssertionError("trim with context");
        System.out.println("PASS: RU/EN alphabets, shift and private fields");
    }
}
