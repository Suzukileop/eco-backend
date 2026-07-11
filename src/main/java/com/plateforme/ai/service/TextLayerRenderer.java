package com.plateforme.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.font.FontRenderContext;
import java.awt.font.LineBreakMeasurer;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.text.AttributedString;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;

/**
 * Renders a text/overlay clip into a transparent ARGB PNG at full canvas size.
 * The output is then fed to FFmpeg's overlay filter for compositing.
 *
 * Uses Java AWT Graphics2D with HarfBuzz + fontconfig per-character font fallback,
 * which correctly resolves emoji glyphs via the system's NotoColorEmoji font.
 */
@Service
@Slf4j
public class TextLayerRenderer {

    /** Reference preview canvas height (must match frontend constant). */
    private static final int CANVAS_REF_HEIGHT = 368;

    /** Paths where a colour-emoji / symbol font might be found on the system. */
    private static final String[] EMOJI_FONT_PATHS = {
        "/usr/share/fonts/noto/NotoColorEmoji.ttf",
        "/usr/share/fonts/truetype/noto/NotoColorEmoji.ttf",
        "/usr/share/fonts/noto/NotoEmoji-Regular.ttf",
        "/usr/share/fonts/truetype/noto/NotoEmoji-Regular.ttf",
    };

    static {
        // Register any available emoji font so AWT's per-character fallback can use it.
        java.awt.GraphicsEnvironment ge = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment();
        for (String path : EMOJI_FONT_PATHS) {
            java.io.File f = new java.io.File(path);
            if (f.exists()) {
                try {
                    Font emoji = Font.createFont(Font.TRUETYPE_FONT, f);
                    ge.registerFont(emoji);
                    break; // register only the first found
                } catch (Exception ignored) {}
            }
        }
    }
    private static final int BASE_MIN = 5, BASE_MAX = 32;
    private static final int SCALE_PCT_MIN = 10, SCALE_PCT_MAX = 500;
    private static final int RENDERED_MIN = 1, RENDERED_MAX = 900;

    // ─── Public API ───────────────────────────────────────────────────────────

    /**
     * Renders a text or overlay clip to a transparent PNG of dimensions (canvasW × canvasH).
     * Returns null if the clip has no renderable content.
     */
    public Path renderToPng(JsonNode clip, int canvasW, int canvasH, Path outputFile) throws IOException {
        String content = clip.path("content").asText(null);
        if (content == null || content.isBlank()) return null;

        BufferedImage img = new BufferedImage(canvasW, canvasH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        setupRenderingHints(g);

        try {
            drawTextClip(g, clip, content, canvasW, canvasH);
        } finally {
            g.dispose();
        }

        ImageIO.write(img, "PNG", outputFile.toFile());
        return outputFile;
    }

    // ─── Core drawing ─────────────────────────────────────────────────────────

    private void drawTextClip(Graphics2D g, JsonNode clip, String content,
                              int canvasW, int canvasH) {
        // ── Resolve font size ──────────────────────────────────────────────────
        int fontSizePx = resolveRenderFontSizePx(clip, canvasH);

        // ── Resolve font ───────────────────────────────────────────────────────
        String family  = clip.path("fontFamily").asText("SansSerif");
        boolean bold   = "bold".equalsIgnoreCase(clip.path("fontWeight").asText("bold"));
        boolean italic = "italic".equalsIgnoreCase(clip.path("fontStyle").asText("normal"));
        int style = (bold ? Font.BOLD : Font.PLAIN) | (italic ? Font.ITALIC : 0);
        Font font = new Font(resolveJavaFontFamily(family), style, fontSizePx);

        // ── Resolve colours ────────────────────────────────────────────────────
        String preset = clip.path("textPreset").asText(null);
        Color textColor  = parseColor(clip.path("fontColor").asText("#ffffff"), 1.0f);
        Color[] gradient = resolveGradientPreset(preset, textColor);
        Color strokeColor  = null;
        float strokeWidth  = 0;
        if (clip.has("strokeColor") && clip.path("strokeWidth").asDouble(0) > 0) {
            strokeColor = parseColor(clip.path("strokeColor").asText("#000000"), 1.0f);
            strokeWidth = (float) clip.path("strokeWidth").asDouble(2);
        } else if (preset != null) {
            // Presets that imply an outline
            strokeColor = resolvePresetStroke(preset);
            strokeWidth = (strokeColor != null) ? resolvePresetStrokeWidth(preset) : 0;
        }

        // ── Background box ─────────────────────────────────────────────────────
        Color bgColor = null;
        float bgAlpha = (float) clip.path("backgroundOpacity").asDouble(0);
        String bgHex  = clip.path("backgroundColor").asText(null);
        if (bgHex != null && !bgHex.isBlank() && bgAlpha > 0.01f) {
            bgColor = parseColor(bgHex, bgAlpha);
        } else if (preset != null) {
            bgColor = resolvePresetBg(preset);
        }

        // ── Shadow ─────────────────────────────────────────────────────────────
        boolean hasShadow   = clip.path("textShadow").asBoolean(false);
        String  shadowHex   = clip.path("textShadowColor").asText("rgba(0,0,0,0.8)");
        float   shadowAlpha = 0.8f;
        Color   shadowColor = parseColor(shadowHex, shadowAlpha);
        float   shadowX     = (float) clip.path("textShadowX").asDouble(2);
        float   shadowY     = (float) clip.path("textShadowY").asDouble(2);
        float   shadowBlur  = (float) clip.path("textShadowBlur").asDouble(4);

        // Force shadow for presets that have them in CSS
        if (!hasShadow && preset != null && presetHasShadow(preset)) {
            hasShadow = true;
            float[] ps = resolvePresetShadow(preset);
            shadowX = ps[0]; shadowY = ps[1]; shadowBlur = ps[2];
            shadowColor = new Color(ps[3] / 255f, ps[4] / 255f, ps[5] / 255f, ps[6] / 255f);
        }

        // ── Position & dimensions ──────────────────────────────────────────────
        double xPct        = clip.path("x").asDouble(50);
        double yPct        = clip.path("y").asDouble(positionToYPct(clip.path("position").asText("center")));
        double boxWidthPct = clip.path("boxWidthPct").asDouble(80);
        double rotation    = clip.path("textRotation").asDouble(
                             clip.path("mediaRotation").asDouble(0));

        int boxW = (int) Math.round(canvasW * boxWidthPct / 100.0);
        boxW = Math.max(boxW, 40);

        // Resolve text alignment
        String align = clip.path("textAlign").asText("center");

        // ── Measure & wrap text ────────────────────────────────────────────────
        FontRenderContext frc = g.getFontRenderContext();
        List<String> lines    = wrapText(content, font, frc, boxW);
        float lineH = (float) (fontSizePx * clip.path("lineHeight").asDouble(1.3));
        float totalH = lines.size() * lineH;

        // ── Compute block origin (top-left of text block) ──────────────────────
        float blockX = (float) (canvasW * xPct / 100.0) - boxW / 2.0f;
        float blockY = (float) (canvasH * yPct / 100.0) - totalH / 2.0f;

        // ── Apply rotation around text block centre ────────────────────────────
        float cx = (float) (canvasW * xPct / 100.0);
        float cy = (float) (canvasH * yPct / 100.0);
        AffineTransform saved = g.getTransform();
        if (Math.abs(rotation) > 0.01) {
            g.rotate(Math.toRadians(rotation), cx, cy);
        }

        // ── Draw background box ────────────────────────────────────────────────
        if (bgColor != null) {
            float padX = fontSizePx * 0.25f;
            float padY = fontSizePx * 0.15f;
            g.setColor(bgColor);
            g.fill(new RoundRectangle2D.Float(
                    blockX - padX, blockY - padY,
                    boxW + padX * 2, totalH + padY * 2, 8, 8));
        }

        // ── Draw each line ─────────────────────────────────────────────────────
        g.setFont(font);
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            float lineY = blockY + (i + 1) * lineH - (lineH - fontSizePx) / 2f;

            // Measure line width for alignment
            TextLayout tl = new TextLayout(line.isEmpty() ? " " : line, font, frc);
            float lineWidth = (float) tl.getBounds().getWidth();

            float lineX;
            if ("right".equals(align))  lineX = blockX + boxW - lineWidth;
            else if ("left".equals(align)) lineX = blockX;
            else lineX = blockX + (boxW - lineWidth) / 2f; // center

            // Shadow
            if (hasShadow) {
                drawTextWithBlur(g, line, font, lineX, lineY,
                        shadowColor, shadowBlur, shadowX, shadowY,
                        strokeColor, strokeWidth);
            }

            // Stroke (outline)
            if (strokeColor != null && strokeWidth > 0) {
                g.setColor(strokeColor);
                g.setStroke(new BasicStroke(strokeWidth * 2,
                        BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                java.awt.font.GlyphVector gv = font.createGlyphVector(frc, line);
                java.awt.Shape shape = gv.getOutline(lineX, lineY);
                g.draw(shape);
            }

            // Main fill
            if (gradient != null && gradient.length == 2) {
                Paint savedPaint = g.getPaint();
                g.setPaint(new GradientPaint(lineX, lineY - fontSizePx, gradient[0],
                        lineX, lineY, gradient[1]));
                g.drawString(line, lineX, lineY);
                g.setPaint(savedPaint);
            } else {
                g.setColor(textColor);
                g.drawString(line, lineX, lineY);
            }

            // Neon glow overlay (additive passes)
            if ("neon".equals(preset)) {
                drawNeonGlow(g, line, font, frc, lineX, lineY, textColor);
            }
        }

        g.setTransform(saved);
    }

    // ─── Text wrapping ────────────────────────────────────────────────────────

    private List<String> wrapText(String text, Font font, FontRenderContext frc, int maxWidth) {
        List<String> result = new ArrayList<>();
        // Split on explicit newlines first
        for (String paragraph : text.split("\n", -1)) {
            if (paragraph.isEmpty()) { result.add(""); continue; }
            AttributedString as = new AttributedString(paragraph);
            as.addAttribute(TextAttribute.FONT, font);
            LineBreakMeasurer measurer = new LineBreakMeasurer(
                    as.getIterator(), BreakIterator.getWordInstance(), frc);
            measurer.setPosition(0);
            int end = paragraph.length();
            while (measurer.getPosition() < end) {
                TextLayout layout = measurer.nextLayout(maxWidth);
                int nextPos = measurer.getPosition();
                result.add(paragraph.substring(
                        nextPos - layout.getCharacterCount(), nextPos));
            }
        }
        return result.isEmpty() ? List.of(text) : result;
    }

    // ─── Shadow with blur ─────────────────────────────────────────────────────

    private void drawTextWithBlur(Graphics2D g, String text, Font font,
                                  float x, float y, Color shadow,
                                  float blur, float offX, float offY,
                                  Color stroke, float strokeW) {
        // Approximate blur with multiple alpha passes
        int passes = Math.max(1, (int) blur);
        float step = blur / passes;
        float alpha = shadow.getAlpha() / 255f / passes;
        for (int p = 0; p <= passes; p++) {
            float d = p * step;
            Color c = new Color(shadow.getRed() / 255f, shadow.getGreen() / 255f,
                    shadow.getBlue() / 255f, Math.min(1f, alpha));
            g.setColor(c);
            g.drawString(text, x + offX - d + d * 2 * (float) Math.random(),
                                y + offY - d + d * 2 * (float) Math.random());
        }
        // Solid shadow
        g.setColor(new Color(shadow.getRed(), shadow.getGreen(), shadow.getBlue(),
                Math.min(255, shadow.getAlpha())));
        g.drawString(text, x + offX, y + offY);
    }

    private void drawNeonGlow(Graphics2D g, String text, Font font, FontRenderContext frc,
                              float x, float y, Color base) {
        // Multiple bright passes with decreasing radius
        Color glow = new Color(
                Math.min(255, base.getRed() + 80),
                Math.min(255, base.getGreen() + 80),
                Math.min(255, base.getBlue() + 80),
                60);
        for (int r = 6; r >= 1; r--) {
            g.setColor(new Color(glow.getRed(), glow.getGreen(), glow.getBlue(),
                    60 - r * 8));
            for (int dx = -r; dx <= r; dx += r) {
                for (int dy = -r; dy <= r; dy += r) {
                    g.drawString(text, x + dx, y + dy);
                }
            }
        }
    }

    // ─── Preset resolvers ─────────────────────────────────────────────────────

    private Color[] resolveGradientPreset(String preset, Color fallback) {
        if (preset == null) return null;
        return switch (preset) {
            case "gradient-gold"    -> new Color[]{new Color(255, 215, 0), new Color(184, 134, 11)};
            case "gradient-fire"    -> new Color[]{new Color(255, 100, 0), new Color(200, 0, 50)};
            case "gradient-ocean"   -> new Color[]{new Color(0, 150, 255), new Color(0, 50, 180)};
            case "gradient-sunset"  -> new Color[]{new Color(255, 150, 50), new Color(220, 50, 120)};
            case "gradient-mint"    -> new Color[]{new Color(80, 220, 160), new Color(30, 160, 120)};
            case "gradient-purple"  -> new Color[]{new Color(180, 80, 255), new Color(100, 20, 200)};
            default -> null;
        };
    }

    private Color resolvePresetBg(String preset) {
        return switch (preset) {
            case "subtitle"  -> new Color(0, 0, 0, 180);
            case "pop-bold"  -> new Color(255, 220, 0, 230);
            case "retro-80s" -> new Color(255, 0, 150, 200);
            default -> null;
        };
    }

    private Color resolvePresetStroke(String preset) {
        return switch (preset) {
            case "outline-white"   -> Color.WHITE;
            case "outline-black"   -> Color.BLACK;
            case "double-outline"  -> Color.BLACK;
            case "comic"           -> Color.BLACK;
            case "horror"          -> new Color(150, 0, 0);
            case "neon"            -> Color.WHITE;
            default -> null;
        };
    }

    private float resolvePresetStrokeWidth(String preset) {
        return switch (preset) {
            case "outline-white", "outline-black" -> 3f;
            case "double-outline", "comic"         -> 4f;
            case "horror"                          -> 2f;
            case "neon"                            -> 1f;
            default -> 0f;
        };
    }

    private boolean presetHasShadow(String preset) {
        return switch (preset) {
            case "shadow-hard", "shadow-soft", "cinematic",
                 "glow-warm", "glow-pink", "neon",
                 "minimal", "pop-bold", "retro-80s" -> true;
            default -> false;
        };
    }

    /** Returns [offX, offY, blur, r, g, b, alpha] */
    private float[] resolvePresetShadow(String preset) {
        return switch (preset) {
            case "shadow-hard"  -> new float[]{3, 3, 0,   0, 0, 0, 0.9f};
            case "shadow-soft"  -> new float[]{2, 4, 8,   0, 0, 0, 0.7f};
            case "cinematic"    -> new float[]{0, 2, 6,   0, 0, 0, 0.8f};
            case "glow-warm"    -> new float[]{0, 0, 10,  255, 180, 50, 0.9f};
            case "glow-pink"    -> new float[]{0, 0, 10,  255, 50,  200, 0.9f};
            case "neon"         -> new float[]{0, 0, 12,  180, 255, 255, 0.8f};
            case "minimal"      -> new float[]{1, 2, 4,   0, 0, 0, 0.6f};
            case "pop-bold"     -> new float[]{3, 3, 0,   0, 0, 0, 1.0f};
            case "retro-80s"    -> new float[]{4, 4, 0,   0, 200, 255, 0.9f};
            default             -> new float[]{2, 2, 4,   0, 0, 0, 0.8f};
        };
    }

    // ─── Font size resolution (mirrors frontend textZoneGeometry.ts) ──────────

    int resolveRenderFontSizePx(JsonNode clip, int canvasH) {
        int base = clampBase(clip.has("textScaleBaseFontSize")
                ? clip.path("textScaleBaseFontSize").asInt(24)
                : deriveBase(clip, canvasH));
        int pct  = clampPct(clip.has("textScalePct")
                ? clip.path("textScalePct").asInt(100)
                : 100);
        int basePx = nominalToCanvasPx(base, canvasH);
        return clampRendered((int) Math.round(basePx * pct / 100.0));
    }

    private int deriveBase(JsonNode clip, int canvasH) {
        if (clip.has("fontSize") && canvasH > 0) {
            int pct = clip.has("textScalePct")
                    ? clip.path("textScalePct").asInt(100) : 100;
            int fs  = clip.path("fontSize").asInt(24);
            double nominal = (fs * (double) CANVAS_REF_HEIGHT * 100.0) /
                    (canvasH * Math.max(pct, 1.0));
            return clampBase((int) Math.round(nominal));
        }
        return 24;
    }

    private int nominalToCanvasPx(int nominal, int canvasH) {
        if (canvasH <= 0) return clampRendered(nominal);
        return clampRendered((int) Math.round((clampBase(nominal) * (double) canvasH) / CANVAS_REF_HEIGHT));
    }

    private int clampBase(int n)     { return Math.max(BASE_MIN, Math.min(BASE_MAX, n)); }
    private int clampPct(int p)      { return Math.max(SCALE_PCT_MIN, Math.min(SCALE_PCT_MAX, p)); }
    private int clampRendered(int r) { return Math.max(RENDERED_MIN, Math.min(RENDERED_MAX, r)); }

    // ─── Utilities ────────────────────────────────────────────────────────────

    private String resolveJavaFontFamily(String css) {
        if (css == null) return Font.SANS_SERIF;
        return switch (css.toLowerCase().replaceAll("['\"]", "").trim()) {
            case "inter", "roboto", "nunito", "poppins",
                 "dm sans", "outfit", "figtree"    -> Font.SANS_SERIF;
            case "arial", "helvetica"               -> Font.SANS_SERIF;
            case "times new roman", "georgia",
                 "playfair display"                -> Font.SERIF;
            case "courier new", "monospace",
                 "jetbrains mono", "fira code"     -> Font.MONOSPACED;
            default -> {
                // Try to load directly from system
                Font f = new Font(css, Font.PLAIN, 12);
                yield f.getFamily().equalsIgnoreCase("Dialog") ? Font.SANS_SERIF : css;
            }
        };
    }

    private double positionToYPct(String position) {
        return switch (position == null ? "center" : position) {
            case "top"    -> 15;
            case "bottom" -> 85;
            default       -> 50;
        };
    }

    private Color parseColor(String hex, float alpha) {
        if (hex == null || hex.isBlank()) return new Color(1f, 1f, 1f, alpha);
        // Handle rgba(...) format
        if (hex.startsWith("rgba") || hex.startsWith("rgb")) {
            try {
                String inner = hex.replaceAll("[rgba()\\s]", "");
                String[] parts = inner.split(",");
                float r = Integer.parseInt(parts[0].trim()) / 255f;
                float g = Integer.parseInt(parts[1].trim()) / 255f;
                float b = Integer.parseInt(parts[2].trim()) / 255f;
                float a = parts.length > 3 ? Float.parseFloat(parts[3].trim()) : alpha;
                return new Color(r, g, b, Math.min(1f, a));
            } catch (Exception e) {
                return new Color(1f, 1f, 1f, alpha);
            }
        }
        // Hex format
        try {
            String h = hex.replace("#", "");
            if (h.length() == 3) h = "" + h.charAt(0) + h.charAt(0) + h.charAt(1) + h.charAt(1) + h.charAt(2) + h.charAt(2);
            if (h.length() == 6) {
                int rgb = Integer.parseInt(h, 16);
                return new Color(((rgb >> 16) & 0xFF) / 255f,
                        ((rgb >> 8) & 0xFF) / 255f,
                        (rgb & 0xFF) / 255f,
                        alpha);
            }
            if (h.length() == 8) {
                int argb = (int) Long.parseLong(h, 16);
                return new Color(((argb >> 16) & 0xFF) / 255f,
                        ((argb >> 8) & 0xFF) / 255f,
                        (argb & 0xFF) / 255f,
                        ((argb >> 24) & 0xFF) / 255f * alpha);
            }
        } catch (Exception ignored) {}
        return new Color(1f, 1f, 1f, alpha);
    }

    private void setupRenderingHints(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,      RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
        g.setRenderingHint(RenderingHints.KEY_RENDERING,         RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,     RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    }
}
