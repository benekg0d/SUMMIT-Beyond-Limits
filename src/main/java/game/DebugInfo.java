package game;

/** Dane do panelu debug (F3), wypelniane przez Game. */
public final class DebugInfo {
    public float fps, fps1Low, frameAvgMs, frameP99Ms, frameMaxMs;
    public int chunks, chunksDrawn;
    public long vertices;
    public int vramMb;
    public int particles, avalanches;
    public float avDist = -1f, avSpeed;
    public String gpu = "?";
}
