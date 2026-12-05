/**
 * En web no hay una app que abra `otpauth://`: el QR se escanea con el
 * teléfono. En mobile la app autenticadora suele estar en el mismo equipo y no
 * se puede escanear la propia pantalla, así que se ofrece abrir el link.
 */
export const canOpenAuthenticatorLink = false;
