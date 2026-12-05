package io.github.md5sha256.realty.database;

/**
 * The block columns of one chunk, as inclusive bounds a query can compare raw block coordinates
 * against: a range on {@code blockX} can use the {@code RealtySign} primary key, where a
 * computed chunk coordinate could not.
 *
 * @param minX the chunk's lowest block x
 * @param maxX the chunk's highest block x
 * @param minZ the chunk's lowest block z
 * @param maxZ the chunk's highest block z
 */
public record ChunkBounds(int minX, int maxX, int minZ, int maxZ) {

    /** The bounds of chunk ({@code chunkX}, {@code chunkZ}); a negative chunk holds negative blocks. */
    public static ChunkBounds ofChunk(int chunkX, int chunkZ) {
        int minX = chunkX * 16;
        int minZ = chunkZ * 16;
        return new ChunkBounds(minX, minX + 15, minZ, minZ + 15);
    }
}
