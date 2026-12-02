package org.telegram.ui.Components.glass;

import org.telegram.messenger.R;

/**
 * What makes a virtual number worth buying, said in words.
 *
 * <p>A number's price comes almost entirely from its shape: 777 is dear and
 * 738291 is not. The buyer needs that stated, because "777" alone does not tell
 * them why they are being asked for three thousand Tomo.
 */
public final class CatNumberFacts {

    /** Prefix every Telegram anonymous number carries. */
    public static final String PREFIX = "+888";

    private CatNumberFacts() {
    }

    /**
     * Groups the digits in threes behind the +888 prefix, the way the number is
     * written on the platform: +888 777 777.
     */
    public static String format(String digits) {
        final StringBuilder sb = new StringBuilder(PREFIX).append(' ');
        for (int i = 0; i < digits.length(); i++) {
            if (i > 0 && (digits.length() - i) % 3 == 0) {
                sb.append(' ');
            }
            sb.append(digits.charAt(i));
        }
        return CatRtl.faDigits(sb.toString());
    }

    /** The pattern's name, for the facts sheet. */
    public static String pattern(String digits) {
        if (digits.isEmpty()) {
            return CatText.get(R.string.CatNumberPatternPlain);
        }
        if (allSame(digits)) {
            return CatText.get(R.string.CatNumberPatternRepeat);
        }
        if (isPalindrome(digits)) {
            return CatText.get(R.string.CatNumberPatternPalindrome);
        }
        if (isSequential(digits)) {
            return CatText.get(R.string.CatNumberPatternSequence);
        }
        if (isRound(digits)) {
            return CatText.get(R.string.CatNumberPatternRound);
        }
        if (isABAB(digits)) {
            return CatText.get(R.string.CatNumberPatternAlternating);
        }
        return CatText.get(R.string.CatNumberPatternPlain);
    }

    /**
     * How scarce the shape is, as a 0..3 tier that matches the market's existing
     * rarity names — the same four words a username gets, so one vocabulary.
     */
    public static int rarity(String digits) {
        if (goodLength(digits) && allSame(digits)) {
            return 0;
        }
        if (goodLength(digits) && (isSequential(digits) || isPalindrome(digits))) {
            return 1;
        }
        if (goodLength(digits) && (isRound(digits) || isABAB(digits))) {
            return 2;
        }
        return 3;
    }

    /** Short numbers are the ones worth anything; a long dial string is not. */
    private static boolean goodLength(String digits) {
        return digits.length() <= 5;
    }

    private static boolean allSame(String d) {
        for (int i = 1; i < d.length(); i++) {
            if (d.charAt(i) != d.charAt(0)) {
                return false;
            }
        }
        return d.length() > 1;
    }

    private static boolean isPalindrome(String d) {
        if (d.length() < 3) {
            return false;
        }
        for (int i = 0, j = d.length() - 1; i < j; i++, j--) {
            if (d.charAt(i) != d.charAt(j)) {
                return false;
            }
        }
        return true;
    }

    /** Every step is one up or one down, in the same direction: 1234, 9876. */
    private static boolean isSequential(String d) {
        if (d.length() < 3) {
            return false;
        }
        final int step = d.charAt(1) - d.charAt(0);
        if (step != 1 && step != -1) {
            return false;
        }
        for (int i = 2; i < d.length(); i++) {
            if (d.charAt(i) - d.charAt(i - 1) != step) {
                return false;
            }
        }
        return true;
    }

    /** Trailing zeros: 1000, 10000. */
    private static boolean isRound(String d) {
        if (d.length() < 3) {
            return false;
        }
        int zeros = 0;
        for (int i = d.length() - 1; i >= 0 && d.charAt(i) == '0'; i--) {
            zeros++;
        }
        return zeros >= 2 && zeros < d.length();
    }

    /** Two digits alternating: 4242, 1212. */
    private static boolean isABAB(String d) {
        if (d.length() < 4 || d.length() % 2 != 0) {
            return false;
        }
        for (int i = 2; i < d.length(); i++) {
            if (d.charAt(i) != d.charAt(i - 2)) {
                return false;
            }
        }
        return d.charAt(0) != d.charAt(1);
    }
}
