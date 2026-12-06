package dev.echoofthedeep.client.dissolve;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.Map;

/**
 * The pixels of entity textures, read back from the GPU once per texture and cached (atlases are read from their
 * sprites instead), so the dissolution cubes can take
 * the real colours of the skin and the armour. Render thread only. Cleared on resource reload; a texture whose GL id
 * changed (a skin re-registered under the same name) is read again.
 */
public final class TexturePixels {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Larger textures are not read back (neutral colour instead): 4096 x 4096 is 64 MiB of pixels. */
    private static final int MAX_PIXELS = 4096 * 4096;
    private static final Map<ResourceLocation, Pixels> CACHE = new HashMap<>();

    private TexturePixels() {
    }

    /** Colours of a texture by UV. */
    interface Source {
        /** The colour at (u, v) as a {@code NativeImage} int (ABGR: red in the low byte); 0 (clear) outside it. */
        int sample(float u, float v);
    }

    /**
     * A texture's pixels as {@code NativeImage} ints (ABGR: red in the low byte), or a null {@code abgr} when it can
     * not be read.
     */
    record Pixels(int glId, int width, int height, int[] abgr) implements Source {
        boolean readable() {
            return abgr != null;
        }

        @Override
        public int sample(float u, float v) {
            int px = Mth.clamp((int) (u * width), 0, width - 1);
            int py = Mth.clamp((int) (v * height), 0, height - 1);
            return abgr[py * width + px];
        }
    }

    /**
     * An atlas (blocks and items) read from its sprites' own images, which the game keeps in memory: no read-back of the
     * whole atlas, which in a large pack is tens of megabytes.
     */
    private record Atlas(TextureAtlas atlas) implements Source {
        @Override
        public int sample(float u, float v) {
            TextureAtlasSprite sprite = spriteAt(atlas, u, v);
            if (sprite == null) {
                return 0;
            }
            SpriteContents contents = sprite.contents();
            int px = Mth.clamp((int) ((u - sprite.getU0()) / (sprite.getU1() - sprite.getU0()) * contents.width()), 0, contents.width() - 1);
            int py = Mth.clamp((int) ((v - sprite.getV0()) / (sprite.getV1() - sprite.getV0()) * contents.height()), 0, contents.height() - 1);
            return contents.getOriginalImage().getPixelRGBA(px, py); // the first frame of an animated sprite
        }
    }

    /** The sprite last found by UV: the quads of one item share it, so most lookups are a bounds check. */
    private static TextureAtlasSprite lastSprite;

    private static TextureAtlasSprite spriteAt(TextureAtlas atlas, float u, float v) {
        TextureAtlasSprite last = lastSprite;
        if (last != null && contains(last, u, v) && atlas.getSprite(last.contents().name()) == last) {
            return last;
        }
        for (TextureAtlasSprite sprite : atlas.getTextures().values()) {
            if (contains(sprite, u, v)) {
                lastSprite = sprite;
                return sprite;
            }
        }
        return null;
    }

    private static boolean contains(TextureAtlasSprite sprite, float u, float v) {
        return u >= sprite.getU0() && u < sprite.getU1() && v >= sprite.getV0() && v < sprite.getV1();
    }

    public static void clear() {
        CACHE.clear();
        lastSprite = null;
    }

    /** The texture's colours, or null if it can not be read (yet). */
    static Source get(ResourceLocation location) {
        AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(location);
        if (texture instanceof TextureAtlas atlas) {
            return new Atlas(atlas);
        }
        int id = texture.getId();
        Pixels cached = CACHE.get(location);
        if (cached == null || cached.glId() != id) {
            cached = download(location, id);
            if (cached == null) {
                return null; // not uploaded yet (e.g. a skin still downloading): try again next frame
            }
            CACHE.put(location, cached);
        }
        return cached.readable() ? cached : null;
    }

    private static Pixels download(ResourceLocation location, int id) {
        RenderSystem.assertOnRenderThread();
        int previousUnit = GlStateManager._getActiveTexture();
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        int previousBinding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            GlStateManager._bindTexture(id);
            int width = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
            int height = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
            if (width <= 0 || height <= 0) {
                return null;
            }
            if ((long) width * height > MAX_PIXELS) {
                return new Pixels(id, width, height, null);
            }
            try (NativeImage image = new NativeImage(width, height, false)) {
                image.downloadTexture(0, false);
                return new Pixels(id, width, height, image.getPixelsRGBA());
            }
        } catch (RuntimeException e) {
            LOGGER.warn("Could not read texture {} for the dissolution cubes, using a neutral colour", location, e);
            return new Pixels(id, 0, 0, null);
        } finally {
            GlStateManager._bindTexture(previousBinding);
            GlStateManager._activeTexture(previousUnit);
        }
    }
}
