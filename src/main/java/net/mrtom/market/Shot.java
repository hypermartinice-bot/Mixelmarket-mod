package net.mrtom.market;

/** Die Kamera-Einstellungen der Kamerafahrt */
public enum Shot {
    ORBIT("Kreisfahrt", Kind.PLAYER),
    FRONT("Von vorne ranfahren", Kind.PLAYER),
    BEHIND("Von hinten wegfahren", Kind.PLAYER),
    SIDE("Seitliche Fahrt", Kind.PLAYER),
    LOW("Von unten", Kind.PLAYER),
    FACE("Nahaufnahme Gesicht", Kind.PLAYER),
    DRONE("Drohne", Kind.ENVIRONMENT),
    LANDSCAPE("Landschaft", Kind.ENVIRONMENT),
    SKY("Himmel", Kind.ENVIRONMENT),
    MOB("Tiere und Monster", Kind.MOB);

    public enum Kind { PLAYER, ENVIRONMENT, MOB }

    public final String title;
    public final Kind kind;

    Shot(String title, Kind kind) {
        this.title = title;
        this.kind = kind;
    }
}
