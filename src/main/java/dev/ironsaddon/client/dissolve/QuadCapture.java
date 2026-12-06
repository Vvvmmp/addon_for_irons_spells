package dev.ironsaddon.client.dissolve;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A buffer source that draws nothing and records the textured quads of the body: per quad its four corners (moved
 * back into the space before the caller's pose, see {@link #begin}), their UVs, the first vertex's colour and the
 * render type's texture. Only body-like render types are kept ({@code entity_*} and {@code armor_*} on a plain
 * texture); glints, glow layers, name-tag text and held items (drawn from texture atlases) are dropped. Render thread
 * only; one instance is reused every frame, so recording allocates nothing once the arrays have grown.
 */
final class QuadCapture implements MultiBufferSource {
    private static final Pattern TEXTURE = Pattern.compile("texture\\[Optional\\[([^\\]]+)\\]");
    /** Per render type: its texture, or {@link #SKIPPED}. Render types are interned, so this stays small. */
    private static final Map<RenderType, ResourceLocation> TEXTURES = new IdentityHashMap<>();
    private static final ResourceLocation SKIPPED = ResourceLocation.fromNamespaceAndPath("irons_addon", "skipped");

    private final Map<RenderType, VertexConsumer> consumers = new IdentityHashMap<>();
    private final Matrix4f inverse = new Matrix4f();

    int quadCount;
    /** Per quad: x, y, z of the four corners. */
    float[] positions = new float[12 * 256];
    /** Per quad: u, v of the four corners. */
    float[] uvs = new float[8 * 256];
    /** Per quad: ARGB vertex colour (tint, e.g. dyed leather). */
    int[] colours = new int[256];
    ResourceLocation[] textures = new ResourceLocation[256];

    /** Starts a recording; positions are mapped by {@code poseInverse}, the inverse of the caller's pose. */
    void begin(Matrix4f poseInverse) {
        inverse.set(poseInverse);
        quadCount = 0;
    }

    /** Ends a recording: keeps any quad still pending in a consumer. */
    void finish() {
        for (VertexConsumer consumer : consumers.values()) {
            if (consumer instanceof Recorder recorder) {
                recorder.flush();
            }
        }
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        VertexConsumer consumer = consumers.get(type);
        if (consumer == null) {
            ResourceLocation texture = textureOf(type);
            // One sink per type: VertexMultiConsumer refuses the same delegate twice (e.g. an item with a glint).
            consumer = texture == null ? new Sink() : new Recorder(texture);
            consumers.put(type, consumer);
        }
        return consumer;
    }

    /** Whether {@code consumer} records body quads (rather than dropping glint, trim or text vertices). */
    static boolean recordsBody(VertexConsumer consumer) {
        return consumer instanceof Recorder;
    }

    /** The texture of a body-like render type, or null if quads of this type are not part of the body. */
    private static ResourceLocation textureOf(RenderType type) {
        ResourceLocation texture = TEXTURES.computeIfAbsent(type, QuadCapture::readTexture);
        return texture == SKIPPED ? null : texture;
    }

    private static ResourceLocation readTexture(RenderType type) {
        String description = type.toString();
        String name = description.startsWith("RenderType[") && description.indexOf(':') > 0
                ? description.substring("RenderType[".length(), description.indexOf(':'))
                : description;
        boolean body = (name.startsWith("entity_") || name.startsWith("armor_"))
                && !name.contains("glint") && !name.equals("entity_shadow");
        Matcher matcher = TEXTURE.matcher(description);
        if (!body || !matcher.find()) {
            return SKIPPED;
        }
        ResourceLocation texture = ResourceLocation.tryParse(matcher.group(1));
        return texture == null || texture.getPath().startsWith("textures/atlas/") ? SKIPPED : texture;
    }

    private void addQuad(ResourceLocation texture, float[] corners, int colour) {
        if (quadCount == colours.length) {
            int grown = quadCount * 2;
            positions = Arrays.copyOf(positions, grown * 12);
            uvs = Arrays.copyOf(uvs, grown * 8);
            colours = Arrays.copyOf(colours, grown);
            textures = Arrays.copyOf(textures, grown);
        }
        for (int i = 0; i < 4; i++) {
            positions[quadCount * 12 + i * 3] = corners[i * 5];
            positions[quadCount * 12 + i * 3 + 1] = corners[i * 5 + 1];
            positions[quadCount * 12 + i * 3 + 2] = corners[i * 5 + 2];
            uvs[quadCount * 8 + i * 2] = corners[i * 5 + 3];
            uvs[quadCount * 8 + i * 2 + 1] = corners[i * 5 + 4];
        }
        colours[quadCount] = colour;
        textures[quadCount] = texture;
        quadCount++;
    }

    /** Collects vertices four at a time into quads of one texture. */
    private final class Recorder implements VertexConsumer {
        private final ResourceLocation texture;
        /** x, y, z, u, v of up to four vertices. */
        private final float[] corners = new float[20];
        private final Vector3f scratch = new Vector3f();
        private int colour = 0xFFFFFFFF;
        private int count;

        Recorder(ResourceLocation texture) {
            this.texture = texture;
        }

        void flush() {
            if (count == 4) {
                addQuad(texture, corners, colour);
            }
            count = 0;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (count == 4) {
                flush();
            }
            inverse.transformPosition(x, y, z, scratch);
            corners[count * 5] = scratch.x;
            corners[count * 5 + 1] = scratch.y;
            corners[count * 5 + 2] = scratch.z;
            corners[count * 5 + 3] = 0;
            corners[count * 5 + 4] = 0;
            count++;
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            if (count == 1) {
                colour = alpha << 24 | red << 16 | green << 8 | blue;
            }
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            if (count > 0) {
                corners[(count - 1) * 5 + 3] = u;
                corners[(count - 1) * 5 + 4] = v;
            }
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float normalX, float normalY, float normalZ) {
            return this;
        }

        @Override
        public void addVertex(float x, float y, float z, int colour, float u, float v, int packedOverlay, int packedLight,
                              float normalX, float normalY, float normalZ) {
            addVertex(x, y, z);
            if (count == 1) {
                this.colour = colour;
            }
            setUv(u, v);
        }
    }

    /** Swallows vertices that are not part of the body. */
    private static final class Sink implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float normalX, float normalY, float normalZ) {
            return this;
        }

        @Override
        public void addVertex(float x, float y, float z, int colour, float u, float v, int packedOverlay, int packedLight,
                              float normalX, float normalY, float normalZ) {
        }
    }
}
