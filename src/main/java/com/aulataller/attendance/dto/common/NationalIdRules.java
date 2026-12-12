package com.aulataller.attendance.dto.common;

/** Formatos admitidos para el documento de identidad. */
public final class NationalIdRules {

    /** Alta de usuario: el mismo patrón que valida el kiosko (6 a 12 dígitos). */
    public static final String NEW_PATTERN = "^\\d{6,12}$";
    public static final String NEW_MESSAGE = "El documento debe tener entre 6 y 12 dígitos";

    /**
     * Consulta o referencia a un usuario ya registrado: solo longitud de la columna (20) y
     * caracteres razonables, para no dejar fuera a usuarios existentes.
     */
    public static final String EXISTING_PATTERN = "^[\\p{L}\\p{N} ._-]{1,20}$";
    public static final String EXISTING_MESSAGE = "El documento no tiene un formato válido";

    private NationalIdRules() {
    }
}
