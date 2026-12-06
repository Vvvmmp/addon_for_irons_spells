package dev.ironsaddon.client.dissolve;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.Map;

/**
 * The pixels of entity textures, read back from the GPU once per texture and cached, so the dissolution cubes can take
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

    /**
     * A texture's pixels as {@code NativeImage} ints (ABGR: red in the low byte), or a null {@code abgr} when it can
     * not be read.
     */
    record Pixels(int glId, int width, int height, int[] abgr) {
        boolean readable() {
            return abgr != null;
        }
    }

    public static void clear() {
        CACHE.clear();
    }

    /** The texture's pixels, or null if it can not be read (yet). */
    static Pixels get(ResourceLocation location) {
        AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(location);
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
