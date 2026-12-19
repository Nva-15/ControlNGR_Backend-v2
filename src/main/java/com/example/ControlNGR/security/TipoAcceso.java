package com.example.ControlNGR.security;

/** Qué puede hacer un rol en el sistema. Acumulativo: cada tipo incluye lo de los de abajo. */
public enum TipoAcceso {
    GERENCIA, JEFATURA, SUPERVISION, PERSONAL;

    public boolean esGestion() { return this != PERSONAL; }
    public boolean esJefatura() { return this == JEFATURA || this == GERENCIA; }
    public boolean esGerencia() { return this == GERENCIA; }
}
