package app.pixelkeys.keyboard;
import java.util.Locale;
final class KeyModel {
    static String[][] rows(boolean ru, boolean symbols, boolean emoji) {
        if (emoji) return new String[][] {
            {"😀","😂","🥰","😍","😎","🤔","😭","😅","😊","🙃"},
            {"👍","❤️","🔥","🙏","🎉","✨","💯","✅","😴","🤝"},
            {"🐱","🐶","🌍","🌈","☀️","🍀","☕","🎵","🚀","🛡️"}};
        if (symbols) return new String[][] {
            {"1","2","3","4","5","6","7","8","9","0"},
            {"@","#","$","%","&","-","+","(",")","/"},
            {"*","\"","'","!",":",";","?","_","=","\\","ё","ъ"}};
        return ru ? new String[][] {
            "й ц у к е н г ш щ з х".split(" "), "ф ы в а п р о л д ж э".split(" "),
            "я ч с м и т ь б ю ъ ё".split(" ")}
            : new String[][] {"q w e r t y u i o p".split(" "), "a s d f g h j k l".split(" "), "z x c v b n m".split(" ")};
    }
    // Twelve equal columns for the main tablet grid. Extra Russian letters
    // are available by long press and in the symbol panel.
    static String[][] tabletRows(boolean ru) {
        return ru ? new String[][] {
            "й ц у к е н г ш щ з х".split(" "), "ф ы в а п р о л д ж э".split(" "),
            "я ч с м и т ь б ю".split(" ")}
            : rows(false,false,false);
    }
    static int scale(int value) { return Math.max(75, Math.min(140,value)); }
    static String label(String key, boolean upper) {
        return upper ? key.toUpperCase(Locale.ROOT) : key;
    }
    static boolean privateField(int inputType) {
        int cls=inputType&15, v=inputType&0xff0;
        return (cls==1 && (v==0x80 || v==0x90 || v==0xe0)) || (cls==2 && v==0x10);
    }
}
