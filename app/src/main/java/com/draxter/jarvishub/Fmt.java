package com.draxter.jarvishub;

import java.util.Locale;

/** Formati di testo senza dipendenze dall'interfaccia (usati anche da esportazione e server). */
public final class Fmt {

    private Fmt() {}

    public static final String[] DAY_SHORT = {"DOM", "LUN", "MAR", "MER", "GIO", "VEN", "SAB"};

    public static String hm(long sec) {
        long m = sec / 60;
        if (m < 60) return m + "m";
        return (m / 60) + "h " + String.format(Locale.US, "%02d", m % 60) + "m";
    }

    public static String num(double v) {
        if (Math.abs(v - Math.round(v)) < 0.05) return String.valueOf(Math.round(v));
        return String.format(Locale.ITALIAN, "%.1f", v);
    }
}
