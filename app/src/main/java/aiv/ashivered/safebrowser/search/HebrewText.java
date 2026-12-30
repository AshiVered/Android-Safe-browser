package aiv.ashivered.safebrowser.search;

import androidx.annotation.NonNull;

import java.text.Normalizer;
import java.util.Locale;

/** Hebrew-aware text normalisation for matching search text. */
public final class HebrewText {

    private HebrewText() { }

    /**
     * Lower-case; strip niqqud, cantillation and accents; final letters → regular letters;
     * every non letter/digit becomes a space; collapse spaces.
     */
    @NonNull
    public static String fold(@NonNull String s) {
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        StringBuilder sb = new StringBuilder(n.length());
        boolean space = true;
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if ((c >= '֑' && c <= 'ׇ' && c != '־')
                    || Character.getType(c) == Character.NON_SPACING_MARK) {
                continue; // niqqud / cantillation / combining accents
            }
            switch (c) {
                case 'ך': c = 'כ'; break;
                case 'ם': c = 'מ'; break;
                case 'ן': c = 'נ'; break;
                case 'ף': c = 'פ'; break;
                case 'ץ': c = 'צ'; break;
                default: break;
            }
            if (Character.isLetterOrDigit(c)) {
                sb.append(c);
                space = false;
            } else if (!space) {
                sb.append(' ');
                space = true;
            }
        }
        int len = sb.length();
        if (len > 0 && sb.charAt(len - 1) == ' ') sb.setLength(len - 1);
        return sb.toString();
    }
}
