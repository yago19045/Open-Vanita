package vanita.client.impl.seedmap;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import vanita.client.EntryPoint;
import vanita.client.mixin.AbstractTextureAccessor;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** The uploaded map tiles, least recently drawn dropped past 256. Render thread only. */
public final class TileTextures {

    public record Key(Dim dim, int level, int x, int z, TilePainter.Layers layers) {
    }

    private static final int MAX = 256;

    private final LinkedHashMap<Key, Identifier> tiles = new LinkedHashMap<>(64, 0.75f, true);
    private int nextId;

    /** The tile's texture, or null; counts as a use for the LRU. */
    public Identifier get(Key key) {
        return tiles.get(key);
    }

    public void put(Key key, int[] argb) {
        int size = MapView.TILE;
        NativeImage image = new NativeImage(size, size, false);
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) image.setPixel(x, y, argb[y * size + x]);
        Identifier id = Identifier.fromNamespaceAndPath(EntryPoint.MOD_ID, "seedmap/tile_" + nextId++);
        DynamicTexture texture = new DynamicTexture(() -> "vanita seedmap tile", image);
        // Nearest: map pixels stay crisp when zoomed past one block a pixel.
        ((AbstractTextureAccessor) texture).setSampler(RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        MC.getTextureManager().register(id, texture);
        Identifier old = tiles.put(key, id);
        if (old != null) MC.getTextureManager().release(old);
        Iterator<Map.Entry<Key, Identifier>> it = tiles.entrySet().iterator();
        while (tiles.size() > MAX && it.hasNext()) {
            MC.getTextureManager().release(it.next().getValue());
            it.remove();
        }
    }

    public void clear() {
        for (Identifier id : tiles.values()) MC.getTextureManager().release(id);
        tiles.clear();
    }
}
