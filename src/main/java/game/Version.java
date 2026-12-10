package game;

/** Wersje: gry, formatu zapisu i generatora swiata (zmiana generatora = inny teren dla tego samego ziarna). */
public final class Version {
    private Version() {}

    public static final String GAME = "0.3.4";
    /** Zwiekszaj, gdy zmienia sie WorldGenerator/Props tak, ze to samo ziarno daje inny swiat. 0.2.0 = 1. */
    public static final int WORLD_GEN = 3;
    public static final int SAVE_FORMAT = 4;

    private static String build;

    /**
     * Znacznik budowy (yyyyMMdd.HHmm) do ekranu menu: czas modyfikacji katalogu klas albo pliku jar,
     * z ktorego uruchomiono gre. Nie wymaga zmian w Gradle; gdy nie da sie ustalic - "dev".
     */
    public static synchronized String build() {
        if (build != null) return build;
        String result = "dev";
        try {
            java.security.CodeSource cs = Version.class.getProtectionDomain().getCodeSource();
            if (cs != null) {
                java.io.File f = new java.io.File(cs.getLocation().toURI());
                java.io.File target = f.isDirectory() ? new java.io.File(f, "game/Version.class") : f;
                if (target.exists()) {
                    result = java.time.LocalDateTime
                            .ofInstant(java.time.Instant.ofEpochMilli(target.lastModified()), java.time.ZoneId.systemDefault())
                            .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd.HHmm"));
                }
            }
        } catch (Exception | LinkageError e) {
            // zostaje "dev"
        }
        build = result;
        return build;
    }
}
