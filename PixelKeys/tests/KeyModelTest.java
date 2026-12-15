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
        System.out.println("PASS: RU/EN alphabets, shift and private fields");
    }
}
