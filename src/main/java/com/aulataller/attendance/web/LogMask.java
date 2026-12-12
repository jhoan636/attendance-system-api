package com.aulataller.attendance.web;

/** Enmascarado de datos personales para los logs. */
public final class LogMask {

    private static final int VISIBLE = 3;

    private LogMask() {
    }

    /** Deja solo los últimos 3 caracteres del documento: {@code 1234567890} → {@code ***890}. */
    public static String document(String nationalId) {
        if (nationalId == null || nationalId.length() <= VISIBLE * 2) {
            return "***";
        }
        return "***" + nationalId.substring(nationalId.length() - VISIBLE);
    }
}
