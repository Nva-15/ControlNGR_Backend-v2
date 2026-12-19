package com.example.ControlNGR.security;

/** La contraseña es correcta pero la cuenta (usuario, empleado o rol) está inactiva. */
public class CuentaInactivaException extends RuntimeException {
    public CuentaInactivaException() {
        super("Cuenta inactiva");
    }
}
