package com.oneuiclone.home.icons

import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Process
import android.os.UserHandle
import com.oneuiclone.home.R
import java.util.Calendar
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Re-implementation of One UI 8.5's icon-tray pipeline (spec §16):
 * layers → emboss highlight (SRC_OVER) → emboss shadow (MULTIPLY) → night layer → icon shape mask (the squircle by default).
 */
class IconFactory(private val context: Context) {

    companion object {
        /** framework-res config_icon_mask on S26 (One UI 8.5). */
        const val ONE_UI_MASK =
            "M99,50C99,6.935,77.063,1,50,1C22.935,1,1,6.935,1,50c0,43.063,21.935,49,49,49C77.063,99,99,93.063,99,50z"
        private const val TRAY_COLOR = 0xFFFEFEFE.toInt()          // ICON_BG_COLOR (-65794)
        private const val NIGHT_LAYER = 0x19000000                  // sLayerColorForNight
        private const val CONTAIN_SCALE = 0.72f                     // DEFAULT_THEME_APPICON_SCALE
        private const val CONTAIN_SCALE_SQUARE = 0.78f
        /**
         * Square icons have ~21 % more corner area than Android's 66 dp circle-safe adaptive zone, so padded
         * foregrounds look zoomed out next to iOS. Under [IconShape.SQUARE], gently zoom adaptive layers up to
         * [SQUARE_ZOOM_TARGET] while keeping foreground content within [SQUARE_ZOOM_MAX_REACH] of the centre
         * (≥ 8.5 % margin on every side) so full-bleed or edge-hugging artwork is never clipped.
         */
        internal const val SQUARE_ZOOM_TARGET = 1.13f
        internal const val SQUARE_ZOOM_MAX_REACH = 0.415f
        private const val SQUARE_PROBE_SIZE = 48
        private const val ANALYSIS_SIZE = 192
        /** Dark icons' plate: near-black, a touch lighter at the top (One UI 8.5 / iOS 18 dark icons). */
        private const val DARK_TOP = 0xFF2E2E31.toInt()
        private const val DARK_BOTTOM = 0xFF141416.toInt()
        /** The dark plate's overall colour (the Zoom In card starts from it). */
        const val DARK_PLATE = 0xFF212123.toInt()
        /** Apps whose monochrome layer themes badly: Themed and Frosted recolour their full icon (createTonal) instead. */
        val FORCE_TONAL = setOf("com.t3tools.t3code")
        /** Chrome, drawn as One UI shows it ([createChrome]) rather than from its own icon, whose layout varies by version. */
        private val CHROME = setOf("com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary")
        private val PHOTOS = setOf("com.google.android.apps.photos")
        /** Instagram, drawn as its crisp white camera glyph in Clear Colour ([drawInstagramGlyph]) so it doesn't wash out on glass. */
        private val INSTAGRAM = setOf("com.instagram.android", "com.instagram.lite")
        /**
         * Pixel / AOSP Camera, drawn as a high-contrast satin graphite camera body with white ring and Google Blue
         * optical lens in Clear Colour ([drawCameraGlyph], option 1 of mockups/camera-frosted-colour-3.html) because
         * its pale-grey body over a pale-grey background otherwise gets keyed out by [clearGlyph].
         */
        private val CAMERA = setOf(
            "com.google.android.GoogleCamera",
            "com.google.android.GoogleCameraGood",
            "com.google.android.GoogleCameraEng",
            "com.android.camera",
            "com.android.camera2",
        )
        /**
         * Clear Colour: apps whose plate-coloured parts inside the symbol stay filled ([fillEnclosed]) rather than cut
         * out to glass, as the date on Calendar's page (user, 0.254: its "31" went see-through). YT Music's ring and
         * WhatsApp's handset are still cut.
         */
        private val CLEAR_KEEP_INSIDE = setOf("com.google.android.calendar", "com.samsung.android.calendar")
        /** The logo's width as a share of the plate (One UI's Chrome: ≈ 74 %; Square/iOS: ≈ 80 %). */
        private const val CHROME_LOGO_FRACTION = 0.74f
        private const val CHROME_LOGO_SQUARE_FRACTION = 0.80f
        /** The Chrome logo's white ring (around the blue centre), as a share of its radius. */
        private const val CHROME_RING = 0.46f
        /** Icon theme › Dot ([homeIcon]'s look): the glyph as an even grid of dots, black on paper or white on black. */
        const val LOOK_DOT = "dot"
        /** Icon theme › Prism: the glyph in a gradient of the app's own colour, on a white or graphite plate. */
        const val LOOK_PRISM = "prism"
        /** Icon theme › Stencil: the glyph cut through a black plate, showing the wallpaper behind the icon frosted. */
        const val LOOK_STENCIL = "stencil"
        /** Icon theme › Satin: the glyph in white, faintly shaded, on a matte black plate (dark in light mode too). */
        const val LOOK_SATIN = "satin"
        private const val DOT_PLATE_LIGHT = 0xFFF3F2ED.toInt()
        private const val DOT_PLATE_DARK = 0xFF141414.toInt()
        private const val DOT_INK_LIGHT = 0xFF151515.toInt()
        private const val DOT_INK_DARK = 0xFFF2F2F2.toInt()
        /** Dots per side, and the share of the plate the grid spans (the glyph is fitted to it). */
        private const val DOT_GRID = 13
        private const val DOT_SPAN = 0.62f
        /** A cell gets a dot when the glyph covers this much of it; the dot's radius as a share of the cell. */
        private const val DOT_MIN = 0.35f
        private const val DOT_RADIUS = 0.38f
        private const val PRISM_PLATE_LIGHT = 0xFFFFFFFF.toInt()
        private const val PRISM_PLATE_DARK = 0xFF1C1D22.toInt()
        /** Stencil's plate, dark in light mode too (the user's choice): black, a touch lighter at the top; its overall colour for the Zoom In card. */
        private const val STENCIL_TOP = 0xFF2A2A30.toInt()
        private const val STENCIL_BOTTOM = 0xFF0B0B0E.toInt()
        private const val STENCIL_PLATE = 0xFF19191D.toInt()
        /** The frost on Stencil's cut-out (white, this opaque), over the blurred wallpaper drawn under the icon. */
        private const val STENCIL_FROST = 0.18f
        /** Satin's plate: black, lighter toward the top-left corner; its overall colour for the Zoom In card. */
        private val SATIN_STOPS = intArrayOf(0xFF38383C.toInt(), 0xFF151517.toInt(), 0xFF070708.toInt())
        private val SATIN_POS = floatArrayOf(0f, 0.38f, 1f)
        private const val SATIN_PLATE = 0xFF141416.toInt()
        /** Satin's glyph: a touch bigger than on the themed plate, near-white, with a faint grey along its lower-right edges. */
        private const val SATIN_GLYPH_SCALE = 1.1f
        private const val SATIN_INK = 0xFFFAFAFB.toInt()
        private const val SATIN_SHADE = 0xFF8A8A93.toInt()
        private const val SATIN_SHADE_ALPHA = 0.35f
        private const val SATIN_DROP_ALPHA = 0.45f
        /** Icon theme › Doodle: sketchbook paper with a wobbly ink outline, the glyph hatched in crayon and outlined in ink. */
        const val LOOK_DOODLE = "doodle"
        /** Icon theme › Sprinkles: pastel frosting tinted with the app's colour, rainbow sprinkles kept off the glyph. */
        const val LOOK_SPRINKLES = "sprinkles"
        /** Icon theme › Comic: the app's colour with halftone dots and an ink border, the glyph yellow in thick ink. */
        const val LOOK_COMIC = "comic"
        /** Comic's ink border round the icon (Icons › Comic border, Prefs.comicBorder); off leaves just the plate. */
        // (each of these four reads another space's value on a thread rendering that space's icons: RenderScope)
        @Volatile private var comicBorderGlobal = true
        var comicBorder: Boolean get() = RenderScope.local.get()?.comicBorder ?: comicBorderGlobal; set(v) { comicBorderGlobal = v }
        /** The icons' contour (One UI's emboss: a light rim along the top, a faint dark one all round; Satin's light rim; Icons › Icon contour, Prefs.iconShine). */
        @Volatile private var iconShineGlobal = true
        var iconShine: Boolean get() = RenderScope.local.get()?.iconShine ?: iconShineGlobal; set(v) { iconShineGlobal = v }
        /** Icons › Icon colour: the colour Themed and Frosted icons take (opaque ARGB), or 0 for the colour palette's (Prefs.themeColor). */
        @Volatile private var themeColorGlobal = 0
        var themeColor: Int get() = RenderScope.local.get()?.themeColor ?: themeColorGlobal; set(v) { themeColorGlobal = v }
        /** Icons › Symbol colour: when true, Themed and Frosted draw their centre symbol in dark charcoal ([DARK_GLYPH_COLOR]) instead of white (Prefs.themeGlyphDark). */
        @Volatile private var themeGlyphDarkGlobal = false
        var themeGlyphDark: Boolean get() = RenderScope.local.get()?.themeGlyphDark ?: themeGlyphDarkGlobal; set(v) { themeGlyphDarkGlobal = v }
        /** Clear Colour: when true, Instagram renders in classic frosted white instead of Sleek Fine-Line Orchid (Prefs.clearInstagramWhite). */
        @Volatile private var clearInstagramWhiteGlobal = false
        var clearInstagramWhite: Boolean get() = RenderScope.local.get()?.clearInstagramWhite ?: clearInstagramWhiteGlobal; set(v) { clearInstagramWhiteGlobal = v }
        /** Packages that support Instagram's Clear Colour white/orchid toggle. */
        val INSTAGRAM_PACKAGES: Set<String> get() = INSTAGRAM
        fun isInstagram(pkg: String?): Boolean = pkg != null && pkg in INSTAGRAM
        /** True when the active icon theme renders Clear Colour (directly or via icon-pack fallback). */
        fun supportsInstagramClearToggle(
            themed: Boolean,
            dark: Boolean,
            minimal: Boolean,
            look: String,
            iconPack: String = "",
            packFallback: PackFallback = PackFallback(),
        ): Boolean =
            if (iconPack.isEmpty()) themed && !dark && !minimal && look == LOOK_CLEAR_COLOUR
            else packFallback.enabled && packFallback.themed && !packFallback.dark && !packFallback.minimal && packFallback.look == LOOK_CLEAR_COLOUR
        /** Dark symbol colour (Icons › Symbol colour › Dark): neutral charcoal (#474747) matching Material You's tone-30 dark glyph luminance without warm tint or pure AMOLED black. */
        const val DARK_GLYPH_CHANNEL = 0x47
        const val DARK_GLYPH_COLOR = 0xFF474747.toInt()

        /**
         * Themed and Frosted icons' plate: the picked [themeColor], or the colour palette's accent (system_accent1_400).
         * The same shade in light and dark mode (0.217: the darker dark-mode shade, accent1_500, is gone).
         */
        fun themeAccent(context: Context): Int =
            if (themeColor != 0) themeColor or 0xFF000000.toInt() else context.getColor(android.R.color.system_accent1_400)

        /** True when this icon style tints its plates/veils with [themeAccent] (Colour palette when themeColor == 0). */
        fun usesPalette(themed: Boolean, dark: Boolean, minimal: Boolean, look: String): Boolean =
            themed && !dark && (look == LOOK_CLEAR_COLOUR || look == LOOK_PIXEL_MATCH || (!minimal && look.isEmpty()))

        /**
         * Estimates Android's Material You Tonal Spot `system_accent1_400` (CIE L* ≈ 60) from a wallpaper's
         * [android.app.WallpaperColors] so previews of not-yet-applied wallpapers show a matching icon theme.
         */
        fun estimateAccent(colors: android.app.WallpaperColors): Int {
            val seed = colors.primaryColor.toArgb()
            val hsl = FloatArray(3)
            androidx.core.graphics.ColorUtils.colorToHSL(seed, hsl)
            // Keep near-grey wallpapers neutral; otherwise moderate saturation like Material You Tonal Spot.
            hsl[1] = if (hsl[1] < 0.08f) hsl[1].coerceAtMost(0.10f) else hsl[1].coerceIn(0.24f, 0.56f)
            // Binary-search HSL lightness to match Material tone 60 (CIE L* = 60, Android's system_accent1_400).
            var lo = 0.20f; var hi = 0.85f
            val lab = DoubleArray(3)
            var out = seed or 0xFF000000.toInt()
            repeat(8) {
                val mid = (lo + hi) * 0.5f
                hsl[2] = mid
                out = androidx.core.graphics.ColorUtils.HSLToColor(hsl) or 0xFF000000.toInt()
                androidx.core.graphics.ColorUtils.colorToLAB(out, lab)
                if (lab[0] < 60.0) lo = mid else hi = mid
            }
            return out
        }

        /** True when two estimated accents are close enough that a small crop nudge shouldn't rebuild preview icons. */
        fun accentSimilar(a: Int, b: Int): Boolean {
            if (a == b) return true
            if (a == 0 || b == 0) return false
            val la = DoubleArray(3); val lb = DoubleArray(3)
            androidx.core.graphics.ColorUtils.colorToLAB(a, la)
            androidx.core.graphics.ColorUtils.colorToLAB(b, lb)
            val dl = la[0] - lb[0]; val da = la[1] - lb[1]; val db = la[2] - lb[2]
            return dl * dl + da * da + db * db < 64.0
        }
        /** Icon theme › Groovy: the glyph cut out of cream, ringed by three 70s stripes in the app's colour family. */
        const val LOOK_GROOVY = "groovy"
        /** The playful looks (the Zoom In card fills in around them: LaunchCard.PLAYFUL_FROM_ALPHA). */
        val PLAYFUL = setOf(LOOK_DOODLE, LOOK_SPRINKLES, LOOK_COMIC, LOOK_GROOVY)
        /**
         * Icon theme › Glass: each app's own icon with a subtle glass finish (soft light from above, a light rim, white
         * parts fading into the plate); at night the symbol in the app's colour on a near-black plate. Modelled on iOS 26.
         */
        const val LOOK_IOS = "ios"
        /**
         * Icon theme › Clear Colour: each app's symbol in its own colours on clear frosted glass (Home draws the blurred
         * wallpaper under it, as for Frosted). The same in light and dark mode. [createClearColour].
         */
        const val LOOK_CLEAR_COLOUR = "clearcolour"
        /**
         * Icon theme › Minimal Colour: Clear Colour's symbol alone, in its own colours, with no plate or glass behind it
         * (as Minimal is Themed's white symbol alone). [createMinimalColour].
         */
        const val LOOK_MINIMAL_COLOUR = "minimalcolour"
        /**
         * Icon theme › Puffy: each app's symbol as a glossy puffed-up sticker in vivid colour, with a light rim and fine
         * dots, on near-black frosted glass with a dot mesh (Neon's N1 mockup, picked 2026-11-30). [createPuffy], [Puffy].
         */
        const val LOOK_PUFFY = "puffy"
        /**
         * Icon theme › Liquid Silk: each app on its own colour filled with soft liquid waves, the symbol in pearl white or
         * in its own colours; colourful logos on white with pastel waves (Neon's N1 Fluid mockup, picked 2026-11-30).
         * [createFluid], [Fluid].
         */
        const val LOOK_FLUID = "fluid"
        /**
         * Icon theme › Quiet Current: plate-less single-hue icons with hue-shifted ramps and an unexpected third
         * colour where overlapping planes meet (Concept 1 of mockups/google-ai-era-opus-mockups.html).
         * [createQuietCurrent], [QuietCurrent].
         */
        const val LOOK_QUIET_CURRENT = "quietcurrent"
        /** Fine strokes on translucent plates. */
        const val LOOK_QUIET = "quiet"
        const val LOOK_CARBON = "carbon"
        /** Icon theme › Cloud Clay: mist-porcelain extruded soft pillows with raised silicone brand symbols (N1). */
        const val LOOK_CLOUD_CLAY = "cloudclay"
        /** Icon theme › Obsidian Tactile: dark charcoal hardware keycaps with concave thumb-dish and status LED (N2). */
        const val LOOK_OBSIDIAN_TACTILE = "obsidiantactile"
        /** Icon theme › Pixel Match: the symbol tinted from the palette on a flat, much deeper (or paler) plate, as Pixel Launcher's. [createPixelMatch]. */
        const val LOOK_PIXEL_MATCH = "pixelmatch"
        /** The looks that show the blurred wallpaper under the icon (Prefs.iconGlass): Stencil's cut-out, Clear Colour's and Puffy's glass. */
        val GLASS_LOOKS = setOf(LOOK_STENCIL, LOOK_CLEAR_COLOUR, LOOK_PUFFY, LOOK_QUIET)
        /**
         * Its veil over the glass is the Icon colour (as Frosted's plate), the Icon transparency see-through at the top and
         * fading to this share of that at the foot (0.231's white veil ran 30 % to 11 %); the glow along its top edge is white (16 %).
         */
        const val CLEAR_VEIL_FOOT = 0.37f
        private const val CLEAR_GLOW = 0x29FFFFFF
        /** The sheen over the symbol's top (27 % white), and its shadow's strength. */
        private const val CLEAR_SHEEN = 0x45FFFFFF
        /** The share of [CLEAR_SHEEN] a mostly black symbol gets (0.275). */
        private const val CLEAR_SHEEN_DARK = 0.25f
        private const val CLEAR_SHADOW = 0.26f
        /**
         * Clear Colour's fine edge: a hairline of shade hugging the symbol, centred (no drop), so the symbol stands
         * out from glass that matches the wallpaper (user, 0.261: mockup K of mockups/icon-contrast-3.html; round 2's
         * drop shadow was "too obvious"). Its blur (sigma, a share of the icon) and strength.
         */
        private const val CLEAR_EDGE_SIGMA = 0.008f
        private const val CLEAR_EDGE = 0.45f
        /** Chrome's logo radius, as a share of the icon. */
        private const val CLEAR_CHROME_RADIUS = 0.37f
        /** Instagram's white camera glyph width on Clear Colour glass, as a share of the icon (matches the real icon's scale). */
        private const val CLEAR_INSTAGRAM_SIZE = 0.68f
        /** A foreground still covering more than this share of the icon once its plate's colour is cut out is the whole art: shown whole. */
        private const val CLEAR_FULL_ART = 0.8f
        /** Under this share left, the cut took the whole symbol. */
        private const val CLEAR_EMPTY = 0.01f
        /** Liquid Silk: a single-colour symbol covering this much of a white plate is a badge ([badge]). */
        private const val BADGE_COVER = 0.30f
        /** clearArt: the outer ring it reads the background from (share of the icon from its centre). */
        private const val ART_RING_IN = 0.40f
        private const val ART_RING_OUT = 0.47f
        /** A pixel counts as coloured above this chroma; a background is a hue when this share of the ring is coloured. */
        private const val ART_CHROMA = 0.3f
        private const val ART_COLOURED_RING = 0.4f
        /** The most saturated share of the ring's main hue family that sets the background's hue and strength. */
        private const val ART_KEY_SHARE = 0.4f
        /** Background by hue: within [ART_HUE_NEAR]°, fading to art by [ART_HUE_FAR]°. By colour: distance [ART_DIST_NEAR]–[ART_DIST_FAR]. */
        private const val ART_HUE_NEAR = 11f
        private const val ART_HUE_FAR = 20f
        /** …and with a colour as strong as the background's: art below [ART_WEAK] of its chroma, background above [ART_STRONG]. */
        private const val ART_WEAK = 0.6f
        private const val ART_STRONG = 0.8f
        private const val ART_DIST_NEAR = 0.09f
        private const val ART_DIST_FAR = 0.2f
        /** The art must keep between these shares of the icon, or it's shown whole. */
        private const val ART_MIN = 0.05f
        private const val ART_MAX = 0.95f
        /**
         * The flood starts only from clear background ([ART_SEED] or less art) and steps only between neighbours this
         * close in colour ([ART_STEP]), so it follows the background's smooth gradient but stops at the art's edge:
         * 0.233–0.237 flooded on by key alone, into Mr. Monopoly's shaded ear and skin (user: "a bit transparent").
         */
        private const val ART_SEED = 0.2f
        /** 0.240: tighter (was 0.05, and any pixel under 0.5 art), as the phone's Monopoly GO icon still lost its ear. */
        private const val ART_STEP = 0.03f
        private const val ART_PROP = 0.35f
        /** [unmixEdges]: a pixel this see-through or more once keyed counts as cut. */
        private const val UNMIX_CUT = 64
        /** A symbol with at least this share of coloured pixels (chroma above [CLEAR_COLOURFUL_CHROMA]) keeps its own colours. */
        private const val CLEAR_COLOURFUL_CHROMA = 0.25f
        private const val CLEAR_COLOURFUL_SHARE = 0.15f
        /** A plain symbol takes its plate's colours only from a plate darker than this (a pale plate wouldn't read on glass). */
        private const val CLEAR_FILL_MAX_LUMINANCE = 0.75f
        /** A plain symbol's black parts in its plate's colour at this brightness (white parts at full). */
        private const val CLEAR_DEEP = 0.32f
        /**
         * Clear Colour legibility for bold red & purple icons (mockup I of mockups/clear-red-purple-round-2.html):
         * icons where at least [CLEAR_RP_SHARE] of the glyph is saturated red/purple get a cool-hue split, 78 %
         * translucent frosted white infill inside walled-in white cutouts (YT Music, Skipii), and a subtle top bevel.
         */
        private const val CLEAR_RP_SHARE = 0.35f
        private const val CLEAR_FROST_INFILL = 0.78f
        private const val CLEAR_RP_BEVEL = 0.34f
        /**
         * Clear Colour / Minimal Colour frosted white (80 % white, #CCFFFFFF): used for Instagram's camera glyph
         * ([drawInstagramGlyph]) and for inverting black/near-black symbols (Threads, Code Chat, X, GitHub, etc.)
         * so they stay legible on frosted glass.
         */
        internal const val CLEAR_FROST_WHITE_ALPHA = 0xCC
        internal const val CLEAR_FROST_WHITE = (CLEAR_FROST_WHITE_ALPHA shl 24) or 0x00FFFFFF
        private const val CLEAR_DARK_INVERT_MIN_SHARE = 0.65f
        private const val CLEAR_DARK_INVERT_MAX_LIGHT = 0.10f
        /** iOS Dark's plate, top to foot (measured), and its overall colour for the Zoom In card. */
        private const val IOS_DARK_TOP = 0xFF333333.toInt()
        private const val IOS_DARK_BOTTOM = 0xFF101010.toInt()
        private const val IOS_DARK_PLATE = 0xFF222222.toInt()
        /**
         * iOS 26 Liquid Glass rim: diagonal specular catchlights (top-left primary glint, shoulder, quiet cross-diagonal,
         * bottom-right secondary bounce) and hairline stroke width as a share of the icon (outer half clipped by [clip]).
         */
        private val IOS_RIM_LIGHT = floatArrayOf(0.56f, 0.14f, 0.05f, 0.38f)
        private val IOS_RIM_DARK = floatArrayOf(0.32f, 0.08f, 0.03f, 0.22f)
        private const val IOS_RIM_WIDTH = 0.020f
        /** How opaque a white part of the symbol is at its foot (1 at its top); subtle enough that logos stay crisp. */
        internal const val IOS_FADE = 0.84f
        private const val DOODLE_PAPER_LIGHT = 0xFFFFFAF0.toInt()
        private const val DOODLE_PAPER_DARK = 0xFF1E1D1B.toInt()
        private const val DOODLE_INK_LIGHT = 0xFF262421.toInt()
        private const val DOODLE_INK_DARK = 0xFFF2EFE6.toInt()
        /** Doodle's crayon for apps with no colour of their own. */
        private const val DOODLE_GREY_LIGHT = 0xFF6B78E6.toInt()
        private const val DOODLE_GREY_DARK = 0xFF9AA6FF.toInt()
        /** Sprinkles' frosting for apps with no colour of their own, and the Zoom In card's start (a neutral frosting). */
        private const val SPRINKLES_GREY = 0xFF7A6CF0.toInt()
        private const val SPRINKLES_PLATE_LIGHT = 0xFFFBEFF3.toInt()
        private const val SPRINKLES_PLATE_DARK = 0xFF2A2222.toInt()
        private val SPRINKLE_COLORS = intArrayOf(0xFFFF5C8A.toInt(), 0xFFFFC93C.toInt(), 0xFF3EC7FF.toInt(), 0xFF7CDB5A.toInt(),
            0xFFB07CFF.toInt(), 0xFFFF8A3C.toInt(), 0xFFFFFFFF.toInt())
        private const val SPRINKLE_COUNT = 16
        private const val COMIC_GREY = 0xFFFF4D6D.toInt()
        private const val COMIC_INK = 0xFF111111.toInt()
        private const val COMIC_YELLOW = 0xFFFFE14D.toInt()
        private const val COMIC_GLYPH_SCALE = 0.97f
        private const val GROOVY_PLATE_LIGHT = 0xFFFBEFD9.toInt()
        private const val GROOVY_PLATE_DARK = 0xFF2B2019.toInt()
        /** Groovy's glyph is smaller than the themed one, to leave room for its stripes; their hue for apps with no colour. */
        private const val GROOVY_GLYPH_SCALE = 0.72f
        private const val GROOVY_GREY_HUE = 20f
        /** Prism's gradient for apps with no colour of their own (by chroma): blue into violet. */
        private const val PRISM_GREY_FROM = 0xFF3D8BFF.toInt()
        private const val PRISM_GREY_TO = 0xFF9B5CFF.toInt()

        /** Icons › Light or dark ([homeIcon]'s lookMode), for the styles that have both: follow dark mode, or one of them always. */
        const val MODE_AUTO = "auto"
        const val MODE_LIGHT = "light"
        const val MODE_DARK = "dark"

        /** Whether a light/dark look or third-party icon pack is drawn in its dark version: [mode], or with dark mode ([systemNight]) for Auto. */
        fun lookNight(mode: String, systemNight: Boolean): Boolean = when (mode) {
            MODE_LIGHT -> false
            MODE_DARK -> true
            else -> systemNight
        }

        /** A look's plate colour (the Zoom In card starts from it); Comic's, which is each app's colour, starts as its ink. */
        fun lookPlate(look: String, night: Boolean): Int = when (look) {
            LOOK_DOT -> if (night) DOT_PLATE_DARK else DOT_PLATE_LIGHT
            LOOK_STENCIL -> STENCIL_PLATE
            LOOK_CARBON -> Carbon.PLATE
            LOOK_CLOUD_CLAY -> Neumorph.CLAY_PLATE
            LOOK_OBSIDIAN_TACTILE -> Neumorph.OBSIDIAN_PLATE
            LOOK_SATIN -> SATIN_PLATE
            LOOK_DOODLE -> if (night) DOODLE_PAPER_DARK else DOODLE_PAPER_LIGHT
            LOOK_SPRINKLES -> if (night) SPRINKLES_PLATE_DARK else SPRINKLES_PLATE_LIGHT
            LOOK_COMIC -> COMIC_INK
            LOOK_GROOVY -> if (night) GROOVY_PLATE_DARK else GROOVY_PLATE_LIGHT
            LOOK_IOS -> if (night) IOS_DARK_PLATE else Color.WHITE
            LOOK_CLEAR_COLOUR, LOOK_MINIMAL_COLOUR -> Color.WHITE
            LOOK_PUFFY -> Puffy.PLATE
            LOOK_FLUID -> Color.WHITE
            LOOK_QUIET_CURRENT -> Color.WHITE
            else -> if (night) PRISM_PLATE_DARK else PRISM_PLATE_LIGHT
        }

        /**
         * The Zoom In card's start colour for a look, or null for the app's own splash colour (Glass in light mode keeps
         * each app's own plate).
         */
        fun lookCard(look: String, night: Boolean): Int? = when {
            look == LOOK_IOS && !night -> null
            // glass: the card grows out of it see-through, in the app's own splash colour, as from Frosted icons
            look == LOOK_CLEAR_COLOUR -> null
            // no plate: the card fills in from nothing behind the symbol (Launcher), in the app's splash colour
            look == LOOK_MINIMAL_COLOUR -> null
            // each app's plate is its own colour, as its splash
            look == LOOK_FLUID -> null
            // no plate: the card fills in from nothing behind the silhouette, in the app's splash colour
            look == LOOK_QUIET_CURRENT -> null
            else -> lookPlate(look, night)
        }

        private val ONE_DOT = arrayOf(
            intArrayOf(22, 22), intArrayOf(96, 2), intArrayOf(169, 22), intArrayOf(189, 96),
            intArrayOf(169, 169), intArrayOf(96, 189), intArrayOf(22, 169), intArrayOf(2, 96),
        )

        /**
         * Temporary (0.168, the white-corner bug on the user's phone): how each icon was made ("package/size" →
         * description), shown by Icons › Icon check.
         */
        val DIAG = Diag()

        /**
         * [DIAG]'s store: what each icon was made from is kept as plain values, and only written out as text when Icon
         * check reads it (the same text as before), not on every icon load.
         */
        class Diag internal constructor() {
            private class Made(val fixed: Int, val src: Class<*>, val adaptive: Boolean, val bg: Class<*>?, val fg: Class<*>?,
                               val mono: Boolean, val styled: Boolean, val own: Boolean, val corner: Int?,
                               val config: Bitmap.Config?, val alpha: Boolean, val premul: Boolean, val width: Int)
            private val made = java.util.concurrent.ConcurrentHashMap<String, Made>()

            operator fun get(key: String): String? = made[key]?.run {
                "loose at made $fixed (cleared), src ${src.simpleName}" +
                    (if (adaptive) " (bg ${bg?.simpleName}, fg ${fg?.simpleName})" else "") +
                    ", mono $mono, styled $styled, own icon $own; made: corner ${cornerText(corner)}, " +
                    "$config alpha $alpha premul $premul ${width}px"
            }

            internal fun record(key: String, fixed: Int, d: Drawable, mono: Boolean, styled: Boolean, own: Boolean, out: Bitmap) {
                val a = d as? AdaptiveIconDrawable
                made[key] = Made(fixed, d.javaClass, a != null, a?.background?.javaClass, a?.foreground?.javaClass, mono, styled,
                    own, if (out.isRecycled) null else out.getPixel(1, 1), out.config, out.hasAlpha(), out.isPremultiplied, out.width)
            }
        }

        /** A corner pixel as [corner] shows it; null = the bitmap was recycled. */
        private fun cornerText(px: Int?): String = if (px == null) "recycled" else px.let {
            "a${Color.alpha(it)}" + if (Color.alpha(it) > 0) " #%06X".format(it and 0xFFFFFF) else ""
        }

        /** A corner pixel just outside every icon shape: its alpha and colour, which should be "a0". */
        fun corner(b: Bitmap): String = cornerText(if (b.isRecycled) null else b.getPixel(1, 1))

        /**
         * Temporary (0.170): the raw premultiplied bytes, which [Bitmap.getPixel] hides (it reports every alpha-0 pixel
         * as 0). "Loose" pixels have colour above their alpha, e.g. alpha 0 with white left in: software drawing skips
         * them but the GPU adds that colour, which would be the white corners. [fix] clears them. Returns the count and
         * the corner's raw R G B A.
         */
        fun loose(b: Bitmap, fix: Boolean = false): Pair<Int, String> {
            if (b.isRecycled || b.config != Bitmap.Config.ARGB_8888) return 0 to "n/a"
            val buf = java.nio.ByteBuffer.allocate(b.byteCount)
            b.copyPixelsToBuffer(buf)
            val a = buf.array()
            val row = b.rowBytes
            val at = row + 4
            val raw = "%02X %02X %02X %02X".format(a[at].toInt() and 255, a[at + 1].toInt() and 255, a[at + 2].toInt() and 255, a[at + 3].toInt() and 255)
            var n = 0
            for (y in 0 until b.height) {
                var i = y * row
                for (x in 0 until b.width) {
                    val al = a[i + 3].toInt() and 255
                    if ((a[i].toInt() and 255) > al || (a[i + 1].toInt() and 255) > al || (a[i + 2].toInt() and 255) > al) {
                        n++
                        if (fix) { a[i] = 0; a[i + 1] = 0; a[i + 2] = 0; if (al == 0) a[i + 3] = 0 }
                    }
                    i += 4
                }
            }
            if (fix && n > 0 && b.isMutable) { buf.rewind(); b.copyPixelsFromBuffer(buf) }
            return n to raw
        }

        /** The icon shape (Icons › Icon shape, [IconShape.current]) in a [size] box. */
        fun maskPath(size: Float): Path = IconShape.path(size)

        /**
         * Safe zoom factor in `[1f, SQUARE_ZOOM_TARGET]` for a foreground whose visible bounds are
         * `[left, top, right, bottom]` inside a `[size]×[size]` viewport. Clamps smoothly down to `1f` as content
         * approaches [SQUARE_ZOOM_MAX_REACH] from the centre so full-bleed or edge-hugging art is never clipped.
         */
        internal fun squareZoomForBounds(left: Int, top: Int, right: Int, bottom: Int, size: Int): Float {
            if (size <= 0 || right <= left || bottom <= top) return 1f
            val half = size / 2f
            val reach = maxOf(half - left, right - half, half - top, bottom - half) / size
            if (reach <= 0f || reach >= SQUARE_ZOOM_MAX_REACH) return 1f
            return (SQUARE_ZOOM_MAX_REACH / reach).coerceIn(1f, SQUARE_ZOOM_TARGET)
        }

        /**
         * Safe Square-icon zoom computed directly from a `[size]×[size]` ARGB probe of an adaptive foreground layer.
         * Transparent-margin logos use their opaque bounds; full-bleed foregrounds that bake a uniform solid plate
         * around a centred symbol measure the symbol against that perimeter colour; photos/illustrations stay `1f`.
         */
        internal fun squareZoomFromPixels(px: IntArray, size: Int): Float {
            if (size <= 0 || px.size < size * size) return 1f
            var l = size; var t = size; var r = -1; var b = -1
            for (y in 0 until size) {
                val row = y * size
                for (x in 0 until size) {
                    if (((px[row + x] ushr 24) and 0xFF) > 26) {
                        if (x < l) l = x
                        if (x > r) r = x
                        if (y < t) t = y
                        if (y > b) b = y
                    }
                }
            }
            if (r < 0) return 1f
            val half = size / 2f
            val reach = maxOf(half - l, (r + 1) - half, half - t, (b + 1) - half) / size
            if (reach < 0.46f) return squareZoomForBounds(l, t, r + 1, b + 1, size)
            val plate = uniformPerimeterColor(px, size) ?: return 1f
            var cl = size; var ct = size; var cr = -1; var cb = -1
            for (y in 0 until size) {
                val row = y * size
                for (x in 0 until size) {
                    val p = px[row + x]
                    if (((p ushr 24) and 0xFF) > 26 && rgbDist(p, plate) > 0.08f) {
                        if (x < cl) cl = x
                        if (x > cr) cr = x
                        if (y < ct) ct = y
                        if (y > cb) cb = y
                    }
                }
            }
            return if (cr < 0) 1f else squareZoomForBounds(cl, ct, cr + 1, cb + 1, size)
        }

        private fun rgbDist(a: Int, b: Int): Float {
            val dr = ((a ushr 16) and 0xFF) - ((b ushr 16) and 0xFF)
            val dg = ((a ushr 8) and 0xFF) - ((b ushr 8) and 0xFF)
            val db = (a and 0xFF) - (b and 0xFF)
            return kotlin.math.sqrt((dr * dr + dg * dg + db * db).toFloat()) / 441.7f
        }

        /** Returns the uniform opaque border colour of a `[size]×[size]` probe, or null if the perimeter varies. */
        private fun uniformPerimeterColor(px: IntArray, size: Int): Int? {
            if (size < 3) return null
            val ref = px[0]
            if (((ref ushr 24) and 0xFF) < 230) return null
            var match = 0
            var total = 0
            fun check(p: Int) {
                total++
                if (((p ushr 24) and 0xFF) >= 230 && rgbDist(p, ref) < 0.05f) match++
            }
            for (x in 0 until size) {
                check(px[x])
                check(px[(size - 1) * size + x])
            }
            for (y in 1 until size - 1) {
                check(px[y * size])
                check(px[y * size + size - 1])
            }
            return if (total > 0 && match >= total * 0.92f) ref else null
        }

        /** Extra inset on each side of a `[size]×[size]` adaptive icon viewport at [zoom] (`1f` → standard 25 % inset). */
        internal fun adaptiveLayerInset(size: Int, zoom: Float = 1f): Int =
            ((1.5f * zoom.coerceAtLeast(1f) - 1f) * 0.5f * size).roundToInt()

        internal fun adaptiveLayerBounds(size: Int, zoom: Float = 1f): Rect {
            val inset = adaptiveLayerInset(size, zoom)
            return Rect(-inset, -inset, size + inset, size + inset)
        }

        /**
         * Top-white and bottom-black alpha intensities for Glass's plate lighting as a function of [plateLum] (`0..1`).
         * Coloured/dark plates get gentle top-to-bottom depth; bright white plates stay clean and luminous instead of
         * turning dingy grey at the foot.
         */
        internal fun iosPlateLightAlphas(plateLum: Float): Pair<Float, Float> {
            val t = ((plateLum - 0.65f) / (0.90f - 0.65f)).coerceIn(0f, 1f)
            val whiteFactor = t * t * (3f - 2f * t)
            val topWhite = 0.11f + (0.05f - 0.11f) * whiteFactor
            val bottomBlack = 0.095f + (0.025f - 0.095f) * whiteFactor
            return topWhite to bottomBlack
        }

        private fun smoothStep(e0: Float, e1: Float, x: Float): Float {
            val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        /**
         * Inverts predominantly black / near-black Clear Colour symbols (Threads, Code Chat, X, GitHub, etc.) into
         * Instagram's frosted white ([CLEAR_FROST_WHITE], #CCFFFFFF) in-place so they keep high contrast on frosted
         * glass. Colourful accents inside a mostly black glyph (e.g. Feedii's yellow dot) stay untouched, while
         * colourful icons with dark details (Waze, Monopoly GO) or dark icons carrying opaque white interiors are
         * left alone. Returns true when any pixel changed.
         */
        internal fun invertDarkClearPixels(px: IntArray): Boolean {
            var dark = 0f
            var all = 0f
            var solidLight = 0f
            var solidAll = 0f
            for (p in px) {
                val a = (p ushr 24) / 255f
                if (a < 0.05f) continue
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                val lum = (r * 0.2126f + g * 0.7152f + b * 0.0722f) / 255f
                val ch = (maxOf(r, g, b) - minOf(r, g, b)) / 255f
                all += a
                dark += a * (1f - smoothStep(0.16f, 0.32f, lum)) * (1f - smoothStep(0.10f, 0.20f, ch))
                if (a >= 0.5f) {
                    solidAll += a
                    solidLight += a * smoothStep(0.55f, 0.75f, lum) * (1f - smoothStep(0.10f, 0.22f, ch))
                }
            }
            if (all <= 0f) return false
            val darkFrac = dark / all
            val lightFrac = if (solidAll > 0f) solidLight / solidAll else 0f
            if (darkFrac < CLEAR_DARK_INVERT_MIN_SHARE || lightFrac > CLEAR_DARK_INVERT_MAX_LIGHT) return false

            val frostScale = CLEAR_FROST_WHITE_ALPHA / 255f
            var changed = false
            for (i in px.indices) {
                val p = px[i]
                val a = p ushr 24
                if (a == 0) continue
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                val ch = (maxOf(r, g, b) - minOf(r, g, b)) / 255f
                val neutral = 1f - smoothStep(0.10f, 0.22f, ch)
                if (neutral <= 0f) continue
                val nr = r + ((255 - r) * neutral).roundToInt()
                val ng = g + ((255 - g) * neutral).roundToInt()
                val nb = b + ((255 - b) * neutral).roundToInt()
                val na = (a * (1f - (1f - frostScale) * neutral)).roundToInt().coerceIn(0, 255)
                val out = (na shl 24) or (nr shl 16) or (ng shl 8) or nb
                if (out != p) {
                    px[i] = out
                    changed = true
                }
            }
            return changed
        }
    }

    private val highlight: Bitmap = decode(R.drawable.oneui_emboss_highlight)
    private val shadow: Bitmap = decode(R.drawable.oneui_emboss_shadow)

    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val highlightPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { blendMode = BlendMode.SRC_OVER }
    private val shadowPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { blendMode = BlendMode.MULTIPLY }
    private val nightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = NIGHT_LAYER
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
    }

    private fun decode(id: Int): Bitmap = BitmapFactory.decodeResource(
        context.resources, id, BitmapFactory.Options().apply { inScaled = false })

    /**
     * This factory's own Icon colour (opaque ARGB, 0 = the colour palette's), or null to follow the saved one
     * ([themeColor]). The Icons page preview draws in colours that aren't saved (and in black and white, to mix
     * any other from) without touching the icons Home draws.
     */
    @Volatile var ownColour: Int? = null
    private fun picked() = ownColour ?: themeColor
    /** [themeAccent] for [picked]. */
    private fun accent(): Int = picked().let { if (it != 0) it or 0xFF000000.toInt() else context.getColor(android.R.color.system_accent1_400) }

    fun isNight(ctx: Context = context): Boolean =
        (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    /** Built-in Launchii theme settings used to style apps not covered by an active third-party icon pack. */
    data class PackFallback(
        val themed: Boolean = false,
        val dark: Boolean = false,
        val minimal: Boolean = false,
        val look: String = "",
        val plateAlpha: Float = 1f,
    ) {
        val enabled: Boolean get() = themed || dark
        val needsGlass: Boolean get() = themed && (plateAlpha < 1f || look in GLASS_LOOKS)
    }

    /** Result of rendering an app icon, including whether this specific icon needs a blurred glass plate behind it. */
    data class RenderedIcon(val icon: Bitmap, val plain: Bitmap, val needsGlass: Boolean = false)

    /**
     * Home screen icon (themed per the settings) to the Apps screen icon (always the app's own colours). Shared by
     * AppRepository and the Wallpaper and style preview.
     */
    fun homeIcon(d: Drawable, size: Int, night: Boolean, themed: Boolean, themeAll: Boolean, plateAlpha: Float,
                 dark: Boolean = false, pkg: String? = null, minimal: Boolean = false, look: String = "",
                 lookMode: String = MODE_AUTO, iconPack: String = "", component: ComponentName? = null,
                 badgeUser: UserHandle? = null, packFallback: PackFallback = PackFallback(),
                 maskUnthemed: Boolean = true, quiet: QuietStyle = QuietStyle()): Pair<Bitmap, Bitmap> =
        homeIconResult(d, size, night, themed, themeAll, plateAlpha, dark, pkg, minimal, look, lookMode, iconPack, component, badgeUser, packFallback, maskUnthemed, quiet)
            .let { it.icon to it.plain }

    /** Like [homeIcon], also reporting whether this individual icon requires blurred wallpaper glass behind it. */
    fun homeIconResult(d: Drawable, size: Int, night: Boolean, themed: Boolean, themeAll: Boolean, plateAlpha: Float,
                       dark: Boolean = false, pkg: String? = null, minimal: Boolean = false, look: String = "",
                       lookMode: String = MODE_AUTO, iconPack: String = "", component: ComponentName? = null,
                       badgeUser: UserHandle? = null, packFallback: PackFallback = PackFallback(),
                       maskUnthemed: Boolean = true, quiet: QuietStyle = QuietStyle()): RenderedIcon {
        val chrome = pkg in CHROME
        val normal = if (chrome) createChrome(size, dark = false) else create(d, size, night)
        if (iconPack.isNotEmpty() && pkg != null) {
            val packNight = lookNight(lookMode, night)
            val themedByPack = runCatching { loadPackThemedIcon(size, iconPack, component, pkg, badgeUser, packNight) }
                .onFailure { android.util.Log.w("IconFactory", "Icon pack failed: $iconPack for $pkg", it) }
                .getOrNull()
            if (themedByPack != null) {
                val fixed = runCatching { loose(themedByPack, fix = true).first }.getOrDefault(-1)
                DIAG.record("$pkg/$size", fixed, d, false, true, false, themedByPack)
                return RenderedIcon(themedByPack, normal, needsGlass = false)
            }
            if (packFallback.enabled) {
                val fb = homeIconResult(
                    d, size, night,
                    themed = packFallback.themed,
                    themeAll = themeAll,
                    plateAlpha = packFallback.plateAlpha,
                    dark = packFallback.dark,
                    pkg = pkg,
                    minimal = packFallback.minimal,
                    quiet = quiet.copy(shape = IconShape.current),
                    look = packFallback.look,
                    lookMode = lookMode,
                )
                return fb.copy(plain = normal, needsGlass = packFallback.needsGlass)
            }
            val masked = if (maskUnthemed) {
                runCatching { loadPackMaskedFallback(d, size, iconPack, component, pkg, packNight) }
                    .onFailure { android.util.Log.w("IconFactory", "Icon pack mask failed: $iconPack for $pkg", it) }
                    .getOrNull()
            } else null
            val out = masked ?: normal
            val fixed = runCatching { loose(out, fix = true).first }.getOrDefault(-1)
            DIAG.record("$pkg/$size", fixed, d, false, masked != null, out === normal, out)
            return RenderedIcon(out, normal, needsGlass = false)
        }
        val forced = pkg in FORCE_TONAL
        // a real themed version only exists for adaptive icons with a monochrome layer
        val hasMono = (d as? android.graphics.drawable.AdaptiveIconDrawable)?.monochrome != null && !forced
        fun outlineSource(): Bitmap {
            val mono = (d as? AdaptiveIconDrawable)?.monochrome
            return if (hasMono && mono != null) monoGlyph(mono, 96)
            else createTonal(d, 96, night, glyphOnly = true, bare = true)
        }
        val styled = themed && look.isNotEmpty() && (hasMono || themeAll || forced)
        val out = when {
            dark && chrome -> createChrome(size, dark = true)
            dark && isGame(pkg) -> normal
            // one odd icon must not take Home down with it (icons load at start, so a throw here crash-loops)
            dark -> runCatching { createDark(d, size) }.onFailure { android.util.Log.w("IconFactory", "Dark icon failed: $pkg", it) }.getOrNull() ?: normal
            // Glass works from each app's own icon, so every app gets it, with a monochrome layer or not
            themed && look == LOOK_IOS -> runCatching { createIos(d, size, lookNight(lookMode, night), pkg) }.onFailure { android.util.Log.w("IconFactory", "Glass icon failed: $pkg", it) }.getOrNull() ?: normal
            // Clear Colour also works from each app's own icon, so every app gets it
            themed && look == LOOK_CLEAR_COLOUR -> runCatching { createClearColour(d, size, pkg, plateAlpha) }.onFailure { android.util.Log.w("IconFactory", "Clear Colour icon failed: $pkg", it) }.getOrNull() ?: normal
            // Puffy too works from each app's own icon, so every app gets it
            themed && look == LOOK_PUFFY -> runCatching { createPuffy(d, size, pkg) }.onFailure { android.util.Log.w("IconFactory", "Puffy icon failed: $pkg", it) }.getOrNull() ?: normal
            // Liquid Silk too works from each app's own icon
            themed && look == LOOK_FLUID -> runCatching { createFluid(d, size, pkg) }.onFailure { android.util.Log.w("IconFactory", "Liquid Silk icon failed: $pkg", it) }.getOrNull() ?: normal
            themed && look == LOOK_CARBON -> runCatching {
                Carbon.render(context, size, pkg, ::outlineSource)
            }.onFailure { android.util.Log.w("IconFactory", "Carbon icon failed: $pkg", it) }.getOrNull() ?: normal
            themed && look == LOOK_CLOUD_CLAY -> runCatching {
                Neumorph.render(Neumorph.Style.CLOUD_CLAY, size, pkg, brandColor(d) ?: 0xFF343D4F.toInt(), fallback = ::outlineSource)
            }.onFailure { android.util.Log.w("IconFactory", "Cloud Clay icon failed: $pkg", it) }.getOrNull() ?: normal
            themed && look == LOOK_OBSIDIAN_TACTILE -> runCatching {
                Neumorph.render(Neumorph.Style.OBSIDIAN_TACTILE, size, pkg, brandColor(d) ?: 0xFF343D4F.toInt(), fallback = ::outlineSource)
            }.onFailure { android.util.Log.w("IconFactory", "Obsidian Tactile icon failed: $pkg", it) }.getOrNull() ?: normal
            themed && look == LOOK_QUIET -> runCatching {
                Quiet.render(size, pkg, quiet, ::outlineSource)
            }.onFailure { android.util.Log.w("IconFactory", "Quiet icon failed: $pkg", it) }.getOrNull() ?: normal
            // Quiet Current works from each app’s own icon, plate-less.
            themed && look == LOOK_QUIET_CURRENT -> runCatching { createQuietCurrent(d, size, pkg) }.onFailure { android.util.Log.w("IconFactory", "Quiet Current icon failed: $pkg", it) }.getOrNull() ?: normal
            themed && look == LOOK_MINIMAL_COLOUR -> runCatching { createMinimalColour(d, size, pkg) }.onFailure { android.util.Log.w("IconFactory", "Minimal Colour icon failed: $pkg", it) }.getOrNull() ?: normal
            themed && look == LOOK_PIXEL_MATCH && (hasMono || themeAll || forced) -> runCatching {
                createPixelMatch(d, size, lookNight(lookMode, night), hasMono)
            }.onFailure { android.util.Log.w("IconFactory", "Pixel Match icon failed: $pkg", it) }.getOrNull() ?: normal
            styled -> runCatching { createLook(d, size, lookNight(lookMode, night), look, hasMono, pkg?.hashCode() ?: 0) }.onFailure { android.util.Log.w("IconFactory", "$look icon failed: $pkg", it) }.getOrNull() ?: normal
            themed && minimal && hasMono -> createMinimal(d, size)
            themed && minimal && (themeAll || forced) -> createTonal(d, size, night, glyphOnly = true)
            themed && hasMono -> createThemed(d, size, night, plateAlpha)
            themed && (themeAll || forced) -> createTonal(d, size, night, plateAlpha)
            else -> normal
        }.also { built ->
            // a loose pixel (colour above its alpha) is invisible to software drawing but drawn by the GPU: clear any
            val fixed = runCatching { loose(built, fix = true).first }.getOrDefault(-1)
            if (pkg != null) DIAG.record("$pkg/$size", fixed, d, hasMono, styled, built === normal, built)
        }
        val glass = themed && (plateAlpha < 1f || look in GLASS_LOOKS)
        return RenderedIcon(out, normal, needsGlass = glass)
    }

    /**
     * Loads and renders an explicit themed icon (including dynamic calendar & dynamic clock) from
     * third-party icon pack [packPackage], or returns `null` when the app is not covered by the pack.
     */
    private fun loadPackThemedIcon(
        size: Int,
        packPackage: String,
        component: ComponentName?,
        pkg: String,
        badgeUser: UserHandle? = null,
        night: Boolean = isNight(),
    ): Bitmap? {
        val pack = IconPackManager.load(context, packPackage, night) ?: return null
        val cal = Calendar.getInstance()
        val dpi = context.resources.displayMetrics.densityDpi
        val packDrawable = pack.loadDrawable(
            component = component,
            pkg = pkg,
            densityDpi = dpi,
            calendarDay = cal.get(Calendar.DAY_OF_MONTH),
            hour24 = cal.get(Calendar.HOUR_OF_DAY),
            minute = cal.get(Calendar.MINUTE),
            second = cal.get(Calendar.SECOND),
        ) ?: return null
        val badged = if (badgeUser != null && badgeUser != Process.myUserHandle()) {
            runCatching { context.packageManager.getUserBadgedIcon(packDrawable, badgeUser) }.getOrDefault(packDrawable)
        } else packDrawable
        return renderPackDrawable(badged, size)
    }

    /** Composites an unthemed app using the third-party pack's own `<iconback>`/`<iconmask>`/`<iconupon>`/`<scale>`, if defined. */
    private fun loadPackMaskedFallback(
        src: Drawable,
        size: Int,
        packPackage: String,
        component: ComponentName?,
        pkg: String,
        night: Boolean = isNight(),
    ): Bitmap? {
        val pack = IconPackManager.load(context, packPackage, night) ?: return null
        val dpi = context.resources.displayMetrics.densityDpi
        val seed = component?.flattenToShortString() ?: pkg
        val assets = pack.loadMaskAssets(seed, dpi) ?: return null
        return compositePackFallback(src, size, assets)
    }

    /** Renders a third-party pack drawable without adding One UI's white tray or emboss, clipped to [IconShape]. */
    private fun renderPackDrawable(d: Drawable, size: Int): Bitmap {
        val layers = blank(size)
        val c = Canvas(layers)
        if (d is AdaptiveIconDrawable) {
            drawAdaptive(c, d, size, opaqueBase = false, allowSquareZoom = false)
        } else {
            drawCenteredFit(c, d, size)
        }
        return clip(layers, size)
    }

    /** Composites an unthemed app icon using the pack's `<iconback>`, `<iconmask>` (`DST_OUT`), `<iconupon>`, and `<scale>`. */
    private fun compositePackFallback(src: Drawable, size: Int, assets: IconPack.MaskAssets): Bitmap {
        // 1. Render original app artwork cleanly without One UI's tray or emboss
        var appBmp = blank(size)
        val appCanvas = Canvas(appBmp)
        if (src is AdaptiveIconDrawable) {
            drawAdaptive(appCanvas, src, size, opaqueBase = false, allowSquareZoom = false)
            // Shape adaptive icons when unmasked or scaled down so full-bleed squares don't show harsh corners inside circular iconbacks.
            if (assets.mask == null || assets.scale < 0.95f) appBmp = clip(appBmp, size)
        } else {
            drawCenteredFit(appCanvas, src, size)
        }

        // 2. Scale centered into foreground buffer and apply iconmask via PorterDuff.Mode.DST_OUT
        val fg = blank(size)
        val fgCanvas = Canvas(fg)
        val scaled = size * assets.scale
        val left = (size - scaled) / 2f
        val top = (size - scaled) / 2f
        fgCanvas.drawBitmap(appBmp, null, RectF(left, top, left + scaled, top + scaled), bitmapPaint)
        appBmp.recycle()

        assets.mask?.let { maskDrawable ->
            val maskBmp = blank(size)
            maskDrawable.setBounds(0, 0, size, size)
            maskDrawable.draw(Canvas(maskBmp))
            val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            }
            fgCanvas.drawBitmap(maskBmp, 0f, 0f, maskPaint)
            maskBmp.recycle()
        }

        // 3. Layer stack: iconback -> masked scaled app icon -> iconupon -> IconShape clip
        val layers = blank(size)
        val c = Canvas(layers)
        assets.back?.let { back ->
            back.setBounds(0, 0, size, size)
            back.draw(c)
        }
        c.drawBitmap(fg, 0f, 0f, bitmapPaint)
        fg.recycle()
        assets.upon?.let { upon ->
            upon.setBounds(0, 0, size, size)
            upon.draw(c)
        }
        return clip(layers, size)
    }

    private fun drawCenteredFit(c: Canvas, d: Drawable, size: Int) {
        val iw = d.intrinsicWidth.takeIf { it > 0 } ?: size
        val ih = d.intrinsicHeight.takeIf { it > 0 } ?: size
        val s = size.toFloat() / max(iw, ih)
        val w = (iw * s).roundToInt().coerceAtLeast(1)
        val h = (ih * s).roundToInt().coerceAtLeast(1)
        val l = (size - w) / 2
        val t = (size - h) / 2
        d.setBounds(l, t, l + w, t + h)
        d.draw(c)
    }

    /** Games keep their own art under Dark icons: it's an illustration, not a logo to restyle. Every other look styles them (the user's choice: Monopoly GO themed in Dot, Prism and the playful looks). */
    @Suppress("DEPRECATION")
    private fun isGame(pkg: String?): Boolean {
        val info = pkg?.let { runCatching { context.packageManager.getApplicationInfo(it, 0) }.getOrNull() } ?: return false
        return info.category == android.content.pm.ApplicationInfo.CATEGORY_GAME ||
            info.flags and android.content.pm.ApplicationInfo.FLAG_IS_GAME != 0
    }

    /**
     * SemAppIconSolution.getColorThemeIcon(): accent background ([themeAccent], the same in light and dark mode) with the
     * monochrome layer tinted white (One UI goes black at night; the user wants white in both), then emboss + mask.
     * Falls back to the normal icon.
     * [plateAlpha] below 1 (glass icons): the background is that see-through, for the glass drawn under it.
     */
    fun createThemed(src: Drawable, size: Int, night: Boolean = isNight(), plateAlpha: Float = 1f): Bitmap {
        val mono = (src as? AdaptiveIconDrawable)?.monochrome ?: return create(src, size, night)
        val res = context.resources
        val accent = accent()
        val bg = (accent and 0x00FFFFFF) or ((plateAlpha.coerceIn(0f, 1f) * 255).roundToInt() shl 24)
        val fg = if (themeGlyphDark) DARK_GLYPH_COLOR else Color.WHITE
        val glyph = mono.constantState?.newDrawable(res)?.mutate() ?: mono.mutate()
        glyph.setTint(fg)
        val themed = AdaptiveIconDrawable(android.graphics.drawable.ColorDrawable(bg), glyph)
        return create(themed, size, night = false, opaqueBase = plateAlpha >= 1f)
    }

    /**
     * Pixel Match icon ([LOOK_PIXEL_MATCH]): the symbol (the monochrome layer, or for apps without one the tonal
     * glyph) in [PixelMatch]'s tint on its flat plate. No contour, as on Pixel.
     */
    private fun createPixelMatch(src: Drawable, size: Int, night: Boolean, hasMono: Boolean): Bitmap {
        val tones = PixelMatch.tones(context, picked(), night)
        val mono = (src as? AdaptiveIconDrawable)?.monochrome
        val glyph = if (hasMono && mono != null) monoGlyph(mono, size) else createTonal(src, size, night, glyphOnly = true, bare = true)
        val layers = blank(size)
        val c = Canvas(layers)
        c.drawColor(tones.plate)
        c.drawBitmap(glyph, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = android.graphics.PorterDuffColorFilter(tones.ink, PorterDuff.Mode.SRC_IN)
        })
        glyph.recycle()
        return clip(layers, size)
    }

    /** Minimal icon: [createThemed]'s glyph on its own, no plate ([minimal]). Falls back to the normal icon. */
    fun createMinimal(src: Drawable, size: Int, darkGlyph: Boolean = false): Bitmap {
        val mono = (src as? AdaptiveIconDrawable)?.monochrome ?: return create(src, size)
        return minimal(monoGlyph(mono, size, if (darkGlyph) DARK_GLYPH_COLOR else Color.WHITE), size)
    }

    /** Closed-folder preview for Frosted icons: just the symbol in the active Symbol colour (light or dark), no plate. */
    fun frostedPreview(src: Drawable, size: Int, night: Boolean, themeAll: Boolean, pkg: String? = null): Bitmap {
        val forced = pkg in FORCE_TONAL
        val hasMono = (src as? AdaptiveIconDrawable)?.monochrome != null && !forced
        return when {
            hasMono -> createMinimal(src, size, darkGlyph = themeGlyphDark)
            themeAll || forced -> createTonal(src, size, night, glyphOnly = true, darkGlyph = themeGlyphDark)
            else -> create(src, size, night)
        }
    }

    /** The monochrome layer in [tint] (white by default), at the size it has on the themed plate, clipped to the mask. */
    private fun monoGlyph(mono: Drawable, size: Int, tint: Int = Color.WHITE): Bitmap {
        val glyph = (mono.constantState?.newDrawable(context.resources)?.mutate() ?: mono.mutate()).apply { setTint(tint) }
        val layers = blank(size)
        glyph.bounds = adaptiveLayerBounds(size, squareZoom(glyph))
        glyph.draw(Canvas(layers))
        return clip(layers, size)
    }

    /**
     * Dot, Prism, Stencil and Satin icons ([LOOK_DOT], [LOOK_PRISM], [LOOK_STENCIL], [LOOK_SATIN]): the themed glyph (the monochrome
     * layer, or the tonal glyph for apps without one) on a plate of the style's own: Dot and Prism follow light and dark mode, Stencil
     * and Satin are dark in both.
     */
    fun createLook(src: Drawable, size: Int, night: Boolean, look: String, hasMono: Boolean, seed: Int = 0): Bitmap {
        val mono = (src as? AdaptiveIconDrawable)?.monochrome
        val glyph = if (hasMono && mono != null) monoGlyph(mono, size) else createTonal(src, size, night, glyphOnly = true, bare = true)
        return when (look) {
            LOOK_DOT -> dots(glyph, size, night)
            LOOK_STENCIL -> stencil(glyph, size)
            LOOK_SATIN -> satin(glyph, size)
            LOOK_DOODLE -> doodle(glyph, size, night, brandColor(src), seed)
            LOOK_SPRINKLES -> sprinkles(glyph, size, night, brandColor(src), seed)
            LOOK_COMIC -> comic(glyph, size, night, brandColor(src))
            LOOK_GROOVY -> groovy(glyph, size, night, brandColor(src))
            else -> prism(glyph, size, night, brandColor(src))
        }
    }

    /**
     * The glyph redrawn as a [DOT_GRID]² grid of even dots, like the Nothing Phone's glyph font: fitted to [DOT_SPAN]
     * of the plate, each cell gets a dot when the glyph covers enough of it. Recycles [glyph].
     */
    private fun dots(glyph: Bitmap, size: Int, night: Boolean): Bitmap {
        val alpha = IntArray(size * size)
        glyph.getPixels(alpha, 0, size, 0, 0, size, size)
        val box = opaqueBounds(glyph)
        glyph.recycle()
        val layers = blank(size)
        val c = Canvas(layers)
        c.drawColor(if (night) DOT_PLATE_DARK else DOT_PLATE_LIGHT)
        if (!box.isEmpty) {
            val span = size * DOT_SPAN
            val cell = span / DOT_GRID
            val o = (size - span) / 2f
            // plate point p shows glyph point box centre + (p - plate centre) / scale
            val scale = (span * 0.96f / max(box.width(), box.height())).coerceIn(0.8f, 1.6f)
            val mid = size / 2f
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (night) DOT_INK_DARK else DOT_INK_LIGHT }
            for (gy in 0 until DOT_GRID) for (gx in 0 until DOT_GRID) {
                val x0 = (box.exactCenterX() + (o + gx * cell - mid) / scale).toInt()
                val y0 = (box.exactCenterY() + (o + gy * cell - mid) / scale).toInt()
                val x1 = (box.exactCenterX() + (o + (gx + 1) * cell - mid) / scale).toInt()
                val y1 = (box.exactCenterY() + (o + (gy + 1) * cell - mid) / scale).toInt()
                var sum = 0f; var k = 0
                for (y in y0 until y1) for (x in x0 until x1) {
                    if (x in 0 until size && y in 0 until size) sum += Color.alpha(alpha[y * size + x]) / 255f
                    k++
                }
                if (k > 0 && sum / k >= DOT_MIN) c.drawCircle(o + (gx + 0.5f) * cell, o + (gy + 0.5f) * cell, cell * DOT_RADIUS, p)
            }
        }
        applyEmboss(c, size)
        return clip(layers, size)
    }

    /**
     * The glyph cut through a black plate: the icon is see-through there but for a faint white frost, over the blurred
     * wallpaper Home draws under it (IconView.plateGlass, as for Frosted icons), so the symbol shows the wallpaper
     * frosted. Recycles [glyph].
     */
    private fun stencil(glyph: Bitmap, size: Int): Bitmap {
        val layers = blank(size)
        val c = Canvas(layers)
        c.drawPaint(Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, 0f, size.toFloat(), STENCIL_TOP, STENCIL_BOTTOM, Shader.TileMode.CLAMP)
        })
        applyEmboss(c, size)
        c.drawBitmap(glyph, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
        c.drawBitmap(glyph, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (255 * STENCIL_FROST).roundToInt() })
        glyph.recycle()
        return clip(layers, size)
    }

    /**
     * The glyph in near-white on a matte black plate with a faint light rim (the user's "Hint" mockup): the glyph a little
     * bigger than on the themed plate, a faint grey along its lower-right edges and a small soft shadow under it, so it
     * reads almost flat. Lengths are in 24ths of the icon, as in the mockup. Recycles [glyph].
     */
    private fun satin(glyph: Bitmap, size: Int): Bitmap {
        val k = size / 24f
        val mid = size / 2f
        // the glyph as a near-white mask, scaled about the centre
        val ink = blank(size)
        Canvas(ink).apply {
            scale(SATIN_GLYPH_SCALE, SATIN_GLYPH_SCALE, mid, mid)
            drawBitmap(glyph, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = android.graphics.PorterDuffColorFilter(SATIN_INK, PorterDuff.Mode.SRC_IN)
            })
        }
        glyph.recycle()

        val layers = blank(size)
        val c = Canvas(layers)
        c.drawPaint(Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, size * 0.7f, size.toFloat(), SATIN_STOPS, SATIN_POS, Shader.TileMode.CLAMP)
        })
        // the rim: a thin light line just inside the edge, brightest at the top (Icon contour)
        if (iconShine) {
            val rim = maskPath(size.toFloat()).apply {
                transform(android.graphics.Matrix().apply { setScale(0.97f, 0.97f, mid, mid) })
            }
            c.drawPath(rim, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 0.42f * k
                shader = android.graphics.LinearGradient(0f, 0f, size * 0.4f, size.toFloat(),
                    intArrayOf(0x61FFFFFF, 0x0FFFFFFF, 0x00FFFFFF, 0x1FFFFFFF), floatArrayOf(0f, 0.3f, 0.75f, 1f), Shader.TileMode.CLAMP)
            })
        }
        // the small soft shadow under the glyph
        val offset = IntArray(2)
        val drop = ink.extractAlpha(Paint().apply { maskFilter = blur(0.4f * k) }, offset)
        c.drawBitmap(drop, offset[0].toFloat(), offset[1] + 0.3f * k, Paint(Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.BLACK; alpha = (255 * SATIN_DROP_ALPHA).roundToInt()
        })
        drop.recycle()
        c.drawBitmap(ink, 0f, 0f, bitmapPaint)
        // the faint shade: the glyph minus a soft copy of itself nudged up-left leaves its lower-right edges
        val shade = blank(size)
        val nudged = ink.extractAlpha(Paint().apply { maskFilter = blur(0.3f * k) }, offset)
        Canvas(shade).apply {
            drawBitmap(ink, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = android.graphics.PorterDuffColorFilter(SATIN_SHADE, PorterDuff.Mode.SRC_IN)
            })
            drawBitmap(nudged, offset[0] - 0.25f * k, offset[1] - 0.32f * k, Paint(Paint.FILTER_BITMAP_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            })
        }
        nudged.recycle()
        c.drawBitmap(shade, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (255 * SATIN_SHADE_ALPHA).roundToInt() })
        shade.recycle()
        ink.recycle()
        return clip(layers, size)
    }

    /** A blur of standard deviation [sigma] px (an SVG stdDeviation), as Android's blur radius. */
    private fun blur(sigma: Float) =
        android.graphics.BlurMaskFilter(max(0.5f, (sigma - 0.5f) / 0.57735f), android.graphics.BlurMaskFilter.Blur.NORMAL)

    // The playful looks (the user's mockup, mockups/icon-themes-playful.html). Lengths are in 24ths of the icon, as there.

    /** [glyph] in [color], [scale]d about the centre. */
    private fun tinted(glyph: Bitmap, size: Int, color: Int, scale: Float = 1f): Bitmap {
        val out = blank(size)
        Canvas(out).apply {
            scale(scale, scale, size / 2f, size / 2f)
            drawBitmap(glyph, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = android.graphics.PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
            })
        }
        return out
    }

    /** [mask] grown by [r] px all round, in [color] (an outline under it): copies stamped around rings out to [r]. */
    private fun grown(mask: Bitmap, size: Int, r: Float, color: Int): Bitmap {
        val out = blank(size)
        val c = Canvas(out)
        val p = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = android.graphics.PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN) }
        c.drawBitmap(mask, 0f, 0f, p)
        // rings about 1.5 px apart, so thin strokes and small dots grow without gaps
        val rings = (r / 1.5f).roundToInt().coerceIn(1, 6)
        for (k in 1..rings) {
            val ring = r * k / rings
            val steps = (2 * Math.PI * ring / 1.5f).roundToInt().coerceIn(8, 48)
            for (i in 0 until steps) {
                val a = 2 * Math.PI * i / steps
                c.drawBitmap(mask, (ring * kotlin.math.cos(a)).toFloat(), (ring * kotlin.math.sin(a)).toFloat(), p)
            }
        }
        return out
    }

    /** [brand] made cheerful at lightness [l]; [grey] for apps with no colour of their own. */
    private fun candy(brand: Int?, l: Float, grey: Int): Int {
        if (brand == null) return grey
        val hsl = FloatArray(3)
        androidx.core.graphics.ColorUtils.colorToHSL(brand, hsl)
        return androidx.core.graphics.ColorUtils.HSLToColor(floatArrayOf(hsl[0], max(hsl[1], 0.78f), l))
    }

    private fun hue(brand: Int?): Float? = brand?.let { FloatArray(3).also { h -> androidx.core.graphics.ColorUtils.colorToHSL(it, h) }[0] }

    /**
     * Sketchbook paper with a wobbly ink outline; the glyph coloured in with a crayon hatch in the app's colour, printed a
     * little off from its ink outline, and tilted a degree or two ([seed]) so no two icons sit quite straight. Recycles [glyph].
     */
    private fun doodle(glyph: Bitmap, size: Int, night: Boolean, brand: Int?, seed: Int): Bitmap {
        val k = size / 24f
        val mid = size / 2f
        val rnd = java.util.Random(seed.toLong())
        val ink = if (night) DOODLE_INK_DARK else DOODLE_INK_LIGHT
        val crayon = candy(brand, if (night) 0.62f else 0.55f, if (night) DOODLE_GREY_DARK else DOODLE_GREY_LIGHT)
        // the hatch: crayon strokes at 35–55°, kept to the glyph
        val hatch = blank(size)
        Canvas(hatch).apply {
            rotate(35f + rnd.nextFloat() * 20f, mid, mid)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = crayon }
            var x = -size.toFloat()
            while (x < size * 2f) { drawRect(x, -size.toFloat(), x + 0.62f * k, size * 2f, p); x += 1.1f * k }
        }
        Canvas(hatch).drawBitmap(glyph, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        // the ink outline: just outside the glyph's edge
        val outline = grown(glyph, size, 0.4f * k, ink)
        Canvas(outline).drawBitmap(glyph, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
        glyph.recycle()

        val layers = blank(size)
        val c = Canvas(layers)
        c.drawColor(if (night) DOODLE_PAPER_DARK else DOODLE_PAPER_LIGHT)
        c.save()
        c.rotate((rnd.nextFloat() - 0.5f) * 6f, mid, mid)
        c.drawBitmap(hatch, 0.55f * k, 0.5f * k, bitmapPaint)
        c.drawBitmap(outline, 0f, 0f, bitmapPaint)
        c.restore()
        hatch.recycle(); outline.recycle()
        // the plate's own outline, drawn by hand: inset so its wobble stays inside the shape
        val edge = maskPath(size.toFloat()).apply { transform(android.graphics.Matrix().apply { setScale(0.92f, 0.92f, mid, mid) }) }
        c.drawPath(edge, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 0.75f * k; color = ink
            strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
            pathEffect = android.graphics.ComposePathEffect(android.graphics.CornerPathEffect(1.5f * k),
                android.graphics.DiscretePathEffect(2.2f * k, 0.3f * k))
        })
        return clip(layers, size)
    }

    /**
     * Pastel frosting tinted with the app's colour (chocolate-dark at night), 16 rainbow sprinkles scattered by [seed] and
     * kept off the glyph, and the glyph in a deeper shade with a thin border. Recycles [glyph].
     */
    private fun sprinkles(glyph: Bitmap, size: Int, night: Boolean, brand: Int?, seed: Int): Bitmap {
        val k = size / 24f
        val rnd = java.util.Random(seed.toLong())
        val base = candy(brand, 0.5f, SPRINKLES_GREY)
        val blend = androidx.core.graphics.ColorUtils::blendARGB
        val plate = if (night) blend(base, 0xFF1B1514.toInt(), 0.78f) else blend(base, Color.WHITE, 0.78f)
        val ink = if (night) blend(base, Color.WHITE, 0.25f) else blend(base, Color.BLACK, 0.12f)

        val sprinkles = blank(size)
        Canvas(sprinkles).apply {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val r = RectF(-1f * k, -0.32f * k, 1f * k, 0.32f * k)
            for (i in 0 until SPRINKLE_COUNT) {
                p.color = SPRINKLE_COLORS[i % SPRINKLE_COLORS.size]
                save()
                translate((2.5f + rnd.nextFloat() * 19f) * k, (2.5f + rnd.nextFloat() * 19f) * k)
                rotate(rnd.nextFloat() * 180f)
                drawRoundRect(r, 0.32f * k, 0.32f * k, p)
                restore()
            }
        }
        val keepOff = grown(glyph, size, 1.02f * k, Color.BLACK)
        Canvas(sprinkles).drawBitmap(keepOff, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
        keepOff.recycle()
        val border = grown(glyph, size, 0.42f * k, if (night) 0xFF2A2020.toInt() else Color.WHITE)
        val face = tinted(glyph, size, ink)
        glyph.recycle()

        val layers = blank(size)
        val c = Canvas(layers)
        c.drawColor(plate)
        c.drawBitmap(sprinkles, 0f, 0f, bitmapPaint)
        c.drawBitmap(border, 0f, 0f, bitmapPaint)
        c.drawBitmap(face, 0f, 0f, bitmapPaint)
        sprinkles.recycle(); border.recycle(); face.recycle()
        applyEmboss(c, size)
        return clip(layers, size)
    }

    /**
     * Pop art: the app's colour with halftone dots fading out toward the top left and a black ink border ([comicBorder]); the glyph in
     * comic-book yellow (white for yellow apps) with a thick ink outline and a hard offset shadow. Recycles [glyph].
     */
    private fun comic(glyph: Bitmap, size: Int, night: Boolean, brand: Int?): Bitmap {
        val k = size / 24f
        val mid = size / 2f
        val plate = candy(brand, if (night) 0.45f else 0.54f, COMIC_GREY)
        val yellowApp = hue(brand)?.let { it in 35f..75f } == true

        val dots = blank(size)
        Canvas(dots).apply {
            rotate(45f, mid, mid)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = androidx.core.graphics.ColorUtils.blendARGB(plate, Color.BLACK, 0.4f) }
            val step = 1.5f * k
            var y = -size * 0.5f
            while (y < size * 1.5f) {
                var x = -size * 0.5f
                while (x < size * 1.5f) { drawCircle(x, y, 0.48f * k, p); x += step }
                y += step
            }
        }
        Canvas(dots).drawPaint(Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, size.toFloat(), size.toFloat(),
                intArrayOf(0x00000000, 0x00000000, Color.BLACK), floatArrayOf(0f, 0.25f, 1f), Shader.TileMode.CLAMP)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        })
        val g = tinted(glyph, size, Color.WHITE, COMIC_GLYPH_SCALE)
        glyph.recycle()
        val outline = grown(g, size, 0.7f * k, COMIC_INK)
        val face = tinted(g, size, if (yellowApp) Color.WHITE else COMIC_YELLOW)
        g.recycle()

        val layers = blank(size)
        val c = Canvas(layers)
        c.drawColor(plate)
        c.drawBitmap(dots, 0f, 0f, bitmapPaint)
        dots.recycle()
        if (comicBorder) {
            val edge = maskPath(size.toFloat()).apply { transform(android.graphics.Matrix().apply { setScale(0.97f, 0.97f, mid, mid) }) }
            c.drawPath(edge, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.9f * k; color = COMIC_INK })
        }
        c.drawBitmap(outline, 0.9f * k, 0.9f * k, bitmapPaint)
        c.drawBitmap(outline, 0f, 0f, bitmapPaint)
        c.drawBitmap(face, 0f, 0f, bitmapPaint)
        outline.recycle(); face.recycle()
        return clip(layers, size)
    }

    /**
     * 70s bubble lettering: the glyph, smaller, cut out of a cream plate (espresso at night) and ringed by three stacked
     * stripes: a deep shade of the app's colour, then two warmer neighbouring hues. Recycles [glyph].
     */
    private fun groovy(glyph: Bitmap, size: Int, night: Boolean, brand: Int?): Bitmap {
        val k = size / 24f
        val plate = if (night) GROOVY_PLATE_DARK else GROOVY_PLATE_LIGHT
        val h = hue(brand) ?: GROOVY_GREY_HUE
        val hsl = { dh: Float, s: Float, l: Float -> androidx.core.graphics.ColorUtils.HSLToColor(floatArrayOf((h + dh) % 360f, s, l)) }
        val stripes = listOf(hsl(0f, 0.62f, if (night) 0.42f else 0.32f) to 2.11f, hsl(22f, 0.8f, 0.52f) to 1.41f, hsl(44f, 0.9f, 0.62f) to 0.7f)
        val g = tinted(glyph, size, Color.WHITE, GROOVY_GLYPH_SCALE)
        glyph.recycle()

        val layers = blank(size)
        val c = Canvas(layers)
        c.drawColor(plate)
        for ((color, r) in stripes) grown(g, size, r * k, color).let { c.drawBitmap(it, 0f, 0f, bitmapPaint); it.recycle() }
        tinted(g, size, plate).let { c.drawBitmap(it, 0f, 0f, bitmapPaint); it.recycle() }
        g.recycle()
        applyEmboss(c, size)
        return clip(layers, size)
    }

    /**
     * The glyph in a gradient from [brand] (top left) into its neighbouring hue, over a soft glow of the same
     * gradient, on a white plate (graphite in dark mode). Recycles [glyph].
     */
    private fun prism(glyph: Bitmap, size: Int, night: Boolean, brand: Int?): Bitmap {
        val (from, to) = prismColors(brand, night)
        val gradient = Paint().apply {
            shader = android.graphics.LinearGradient(size * 0.2f, size * 0.2f, size * 0.8f, size * 0.8f, from, to, Shader.TileMode.CLAMP)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        }
        val offset = IntArray(2)
        val blur = glyph.extractAlpha(Paint().apply {
            maskFilter = android.graphics.BlurMaskFilter(size * 0.06f, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }, offset)
        val glow = blank(size)
        Canvas(glow).apply {
            drawBitmap(blur, offset[0].toFloat(), offset[1] + size * 0.035f, Paint(Paint.FILTER_BITMAP_FLAG))
            drawPaint(gradient)
        }
        blur.recycle()
        Canvas(glyph).drawPaint(gradient)

        val layers = blank(size)
        val c = Canvas(layers)
        c.drawColor(if (night) PRISM_PLATE_DARK else PRISM_PLATE_LIGHT)
        c.drawBitmap(glow, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = if (night) 140 else 102 })
        c.drawBitmap(glyph, 0f, 0f, bitmapPaint)
        glow.recycle()
        glyph.recycle()
        applyEmboss(c, size)
        return clip(layers, size)
    }

    /** Prism's gradient: [brand] made vivid, into the hue 42° on (yellows on white: back toward orange); blue into violet for apps with no colour. */
    private fun prismColors(brand: Int?, night: Boolean): Pair<Int, Int> {
        if (brand == null) return PRISM_GREY_FROM to PRISM_GREY_TO
        val hsl = FloatArray(3)
        androidx.core.graphics.ColorUtils.colorToHSL(brand, hsl)
        val s = max(hsl[1], 0.8f)
        // a yellow darkened to read on white goes olive, more so toward green: on white it runs toward orange instead
        val yellow = !night && hsl[0] in 35f..80f
        val h = if (yellow) hsl[0] - 8f else hsl[0]
        val next = if (yellow) (hsl[0] + 320f) % 360f else (hsl[0] + 42f) % 360f
        return readable(h, s, if (night) 0.62f else 0.55f, night) to readable(next, s, if (night) 0.65f else 0.58f, night)
    }

    /** That colour, darkened until it reads on the white plate (yellows) or lightened until it reads on graphite (blues). */
    private fun readable(h: Float, s: Float, l: Float, night: Boolean): Int {
        var lightness = l
        var c = androidx.core.graphics.ColorUtils.HSLToColor(floatArrayOf(h, s, lightness))
        while (if (night) Color.luminance(c) < 0.22f && lightness < 0.85f else Color.luminance(c) > 0.3f && lightness > 0.25f) {
            lightness += if (night) 0.02f else -0.02f
            c = androidx.core.graphics.ColorUtils.HSLToColor(floatArrayOf(h, s, lightness))
        }
        return c
    }

    /**
     * The app's own colour: the hue (in 15° steps) its coloured pixels weigh most in, by chroma, averaged; null for an
     * icon with next to no colour (judged by chroma, never HSL saturation, which is high for any tint near white).
     */
    private fun brandColor(src: Drawable): Int? {
        val s = 48
        val b = blank(s)
        val c = Canvas(b)
        if (src is AdaptiveIconDrawable) drawAdaptive(c, src, s, allowSquareZoom = false) else drawLegacy(c, src, s)
        val px = IntArray(s * s)
        b.getPixels(px, 0, s, 0, 0, s, s)
        b.recycle()
        val weight = FloatArray(24)
        val r = FloatArray(24); val g = FloatArray(24); val bl = FloatArray(24)
        val hsl = FloatArray(3)
        for (p in px) {
            val ch = chroma(p)
            if (ch < 0.2f || Color.alpha(p) < 128) continue
            androidx.core.graphics.ColorUtils.colorToHSL(p, hsl)
            val k = (hsl[0] / 15f).toInt().coerceIn(0, 23)
            weight[k] += ch; r[k] += Color.red(p) * ch; g[k] += Color.green(p) * ch; bl[k] += Color.blue(p) * ch
        }
        val best = weight.indices.maxByOrNull { weight[it] } ?: return null
        if (weight[best] < s * s * 0.02f) return null
        return Color.rgb((r[best] / weight[best]).roundToInt(), (g[best] / weight[best]).roundToInt(), (bl[best] / weight[best]).roundToInt())
    }

    /**
     * A white glyph at the size it has on the themed plate (so Minimal icons line up with Themed and Frosted ones),
     * over a soft shadow so it still reads on a light wallpaper. Recycles [glyph].
     */
    private fun minimal(glyph: Bitmap, size: Int, edge: Boolean = false): Bitmap {
        val out = blank(size)
        val c = Canvas(out)
        val offset = IntArray(2)
        val shadow = glyph.extractAlpha(Paint().apply {
            maskFilter = android.graphics.BlurMaskFilter(size * 0.03f, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }, offset)
        c.drawBitmap(shadow, offset[0].toFloat(), offset[1] + size * 0.012f, Paint(Paint.FILTER_BITMAP_FLAG).apply { color = 0x47000000 })
        if (edge) symbolEdge(c, glyph, size)
        c.drawBitmap(glyph, 0f, 0f, bitmapPaint)
        shadow.recycle()
        glyph.recycle()
        return out
    }

    /**
     * Forced theme icon for apps without a monochrome layer ("tonal"): the icon's own background becomes the
     * theme plate, detail that stands out from it moves toward the glyph colour (white) and
     * detail on the other side of the background moves toward a deep accent. Flat logos come
     * out like a real monochrome glyph; illustrations keep their shading. [plateAlpha] as for [createThemed]: the
     * plate is see-through by that much, the glyph (and detail moving away from the plate) stays solid.
     * [glyphOnly]: just the white glyph, for Minimal icons ([minimal]); [bare] leaves out Minimal's shadow (Dot, Prism).
     * A see-through plate ([plateAlpha] below 1, Frosted) gets the white glyph alone over it, as [createThemed] draws the
     * monochrome layer: the tones toward the accent made art like Monopoly GO's come out pink among white symbols, and
     * paler in a closed folder (whose preview is the white glyph) than open (user, 0.252).
     */
    fun createTonal(src: Drawable, size: Int, night: Boolean = isNight(), plateAlpha: Float = 1f, glyphOnly: Boolean = false,
                    bare: Boolean = false, darkGlyph: Boolean = !glyphOnly && themeGlyphDark): Bitmap {
        val res = context.resources
        val plate = accent()
        // light or dark glyph (Icons › Symbol colour); detail on the other side of the plate goes the opposite way
        val glyph = if (darkGlyph) DARK_GLYPH_COLOR else Color.WHITE
        val away = if (darkGlyph) {
            if (picked() != 0) androidx.core.graphics.ColorUtils.blendARGB(plate, Color.WHITE, 0.45f)
            else res.getColor(android.R.color.system_accent1_100, null)
        } else {
            if (picked() != 0) androidx.core.graphics.ColorUtils.blendARGB(plate, Color.BLACK, 0.5f)
            else res.getColor(android.R.color.system_accent1_700, null)
        }

        val layers = blank(size)
        val c = Canvas(layers)
        val n = size * size
        val px = IntArray(n)
        val bg = IntArray(n)
        if (src is AdaptiveIconDrawable) {
            // per-pixel reference: the background layer on its own (handles gradient backgrounds)
            c.drawColor(Color.BLACK)
            val zoom = squareZoom(src.foreground)
            val bounds = adaptiveLayerBounds(size, zoom)
            src.background?.let { it.bounds = bounds; it.draw(c) }
            layers.getPixels(bg, 0, size, 0, 0, size, size)
            drawAdaptive(c, src, size, zoomOverride = zoom)
            layers.getPixels(px, 0, size, 0, 0, size, size)
        } else {
            drawLegacy(c, src, size)
            layers.getPixels(px, 0, size, 0, 0, size, size)
            bg.fill(ringMedian(px, size))
        }

        val lum = FloatArray(n)
        val lumBg = FloatArray(n)
        val dist = FloatArray(n)
        for (i in 0 until n) {
            lum[i] = luminance(px[i]); lumBg[i] = luminance(bg[i])
            val dr = Color.red(px[i]) - Color.red(bg[i])
            val dg = Color.green(px[i]) - Color.green(bg[i])
            val db = Color.blue(px[i]) - Color.blue(bg[i])
            dist[i] = kotlin.math.sqrt((dr * dr + dg * dg + db * db).toFloat()) / 255f
        }
        // polarity: content that is mostly darker than its background (logo on a white tray) should still
        // become the glyph, so flip which side of the background maps to it
        var sum = 0f
        for (i in 0 until n) if (dist[i] > 0.15f) sum += lum[i] - lumBg[i]
        val pol = if (sum < 0f) -1f else 1f
        // contrast stretch: the strongest glyph-side detail (95th percentile) always reaches the full glyph
        // colour, so low-contrast art (light grey on white) doesn't come out faint
        val hist = IntArray(256)
        var count = 0
        for (i in 0 until n) {
            val d = (lum[i] - lumBg[i]) * pol
            if (d > 0.02f) { hist[(d * 255).roundToInt().coerceIn(0, 255)]++; count++ }
        }
        var stretch = 1f
        if (count > 0) {
            var acc = 0; var b = 0
            while (b < 255 && acc + hist[b] < count * 0.95f) { acc += hist[b]; b++ }
            stretch = max(b / 255f, 0.08f)
        }

        for (i in 0 until n) {
            val lb = lumBg[i]
            val d = (lum[i] - lb) * pol
            val toward = max(minOf(if (pol > 0) 1f - lb else lb, stretch), 0.05f)
            val from = max(if (pol > 0) lb else 1f - lb, 0.05f)
            // saturated detail at the background's luminance (e.g. TikTok's cyan/red) still reads as glyph
            val chroma = (dist[i] - kotlin.math.abs(lum[i] - lb) * 1.2f).coerceIn(0f, 1f)
            val up = (Math.pow((d / toward).coerceIn(0f, 1f).toDouble(), 0.75).toFloat() + chroma * 0.6f).coerceAtMost(1f)
            val dn = Math.pow((-d / from).coerceIn(0f, 1f).toDouble(), 0.9).toFloat()
            // glyph only: faint detail (a tile a shade off its background) would show as a see-through square
            val gVal = if (darkGlyph) DARK_GLYPH_CHANNEL else 255
            if (glyphOnly) { px[i] = Color.argb((255 * smooth(0.22f, 0.6f, up)).roundToInt(), gVal, gVal, gVal); continue }
            if (plateAlpha < 1f) {
                // the symbol (as glyphOnly) over the plate at plateAlpha, composited
                val g = smooth(0.22f, 0.6f, up)
                val pa = plateAlpha.coerceIn(0f, 1f) * (1f - g)
                val a = pa + g
                fun ch(p: Int) = if (a <= 0f) 0 else ((p * pa + gVal * g) / a).roundToInt().coerceIn(0, 255)
                px[i] = Color.argb((255 * a).roundToInt().coerceIn(0, 255), ch(Color.red(plate)), ch(Color.green(plate)), ch(Color.blue(plate)))
                continue
            }
            val solid = max(up, dn)
            px[i] = Color.argb((255 * (plateAlpha + (1f - plateAlpha) * solid)).roundToInt().coerceIn(0, 255),
                tone(Color.red(plate), Color.red(glyph), Color.red(away), up, dn),
                tone(Color.green(plate), Color.green(glyph), Color.green(away), up, dn),
                tone(Color.blue(plate), Color.blue(glyph), Color.blue(away), up, dn),
            )
        }
        layers.setPixels(px, 0, size, 0, 0, size, size)
        if (glyphOnly) return clip(layers, size).let { if (bare) it else minimal(it, size) }
        applyEmboss(c, size)
        return clip(layers, size)
    }

    /**
     * Dark icon, worked out for any app the way iOS 18 makes its dark icons (no per-app artwork): the icon's
     * foreground is lifted off its background onto a dark plate. A simple two-tone logo (a white glyph on a brand
     * colour, like Phone's handset on green) takes the brand colour onto the glyph. A colourful one keeps its colours,
     * with near-black detail turned light so it doesn't vanish. A foreground that carries its own light and dark
     * (Waze's white ghost with its black outline and face) is kept as drawn. When no foreground separates cleanly
     * (photos, busy art), null: the icon stays as it is.
     *
     * Foreground: an adaptive icon's foreground layer, less whatever in it matches the background layer under it
     * (Maps draws a white tile, with a drop shadow, into its foreground); a legacy (or one-layer) icon is split by
     * colour distance from the ring just inside the mask edge.
     */
    fun createDark(src: Drawable, size: Int): Bitmap? {
        val work = darkGlyph(src, size) ?: return null
        val layers = blank(size)
        val lc = Canvas(layers)
        lc.drawPaint(Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, 0f, size.toFloat(), DARK_TOP, DARK_BOTTOM, Shader.TileMode.CLAMP)
        })
        lc.drawBitmap(work, 0f, 0f, bitmapPaint)
        work.recycle()
        applyEmboss(lc, size)
        return clip(layers, size)
    }

    /** [createDark]'s foreground, lifted off its background and recoloured for a dark plate; null when none separates. */
    private fun darkGlyph(src: Drawable, size: Int): Bitmap? {
        val n = size * size
        val work = blank(size)
        val c = Canvas(work)
        val fg = IntArray(n)
        var brand = Color.BLACK
        var split = false
        if (src is AdaptiveIconDrawable && src.foreground != null) {
            val layerBounds = adaptiveLayerBounds(size, squareZoom(src.foreground))
            src.background?.let { it.bounds = layerBounds; it.draw(c) }
            val bg = IntArray(n)
            work.getPixels(bg, 0, size, 0, 0, size, size)
            brand = averageColor(bg) ?: Color.BLACK
            work.eraseColor(Color.TRANSPARENT)
            src.foreground.bounds = layerBounds
            src.foreground.draw(c)
            work.getPixels(fg, 0, size, 0, 0, size, size)
            keyOutBackground(fg, bg, size)
            split = coverage(fg, size) in 0.02f..0.85f
        }
        if (!split) {
            work.eraseColor(Color.TRANSPARENT)
            if (src is AdaptiveIconDrawable) drawAdaptive(c, src, size) else drawLegacy(c, src, size)
            val px = IntArray(n)
            work.getPixels(px, 0, size, 0, 0, size, size)
            brand = ringMedian(px, size)
            for (i in 0 until n) {
                val p = px[i]
                val d = colorDistance(p, brand)
                val a = smooth(0.09f, 0.22f, d) * Color.alpha(p) / 255f
                fg[i] = (p and 0x00FFFFFF) or ((a * 255).roundToInt() shl 24)
            }
            unblendEdges(fg, px, IntArray(n) { brand }, size)
            val cov = coverage(fg, size)
            if (cov < 0.02f || cov > 0.8f) { work.recycle(); return null }
        }

        // two-tone? most of the solid foreground is white-ish (a glyph made to sit on the brand colour). A foreground
        // with white and near-black parts both is a self-contained drawing, kept as it is
        val hsl = FloatArray(3)
        var solid = 0f
        var white = 0f
        var black = 0f
        for (p in fg) {
            val a = Color.alpha(p) / 255f
            if (a < 0.5f) continue
            androidx.core.graphics.ColorUtils.colorToHSL(p, hsl)
            solid += a
            if (chroma(p) < 0.1f && hsl[2] > 0.72f) white += a
            if (hsl[2] < 0.2f) black += a
        }
        val drawn = solid > 0f && white / solid > 0.2f && black / solid > 0.06f
        val tint = if (!drawn && solid > 0f && white / solid > 0.6f) glyphTint(brand) else null

        for (i in 0 until n) {
            val p = fg[i]
            val a = Color.alpha(p)
            if (a == 0) continue
            androidx.core.graphics.ColorUtils.colorToHSL(p, hsl)
            // by chroma, not HSL saturation: that's 1 for any tint at all near white or black (an edge of a white logo
            // over the brand colour, 252,251,255), which kept such pixels white in a dotted line around Life360's logo
            val neutral = (1f - chroma(p) / 0.2f).coerceIn(0f, 1f)
            var out = p or (0xFF shl 24)
            if (tint != null) {
                // white parts take the brand colour, shaded by how light they were; coloured parts stay
                val w = neutral * smooth(0.5f, 0.8f, hsl[2])
                val shaded = androidx.core.graphics.ColorUtils.blendARGB(Color.BLACK, tint, (0.55f + 0.45f * hsl[2]).coerceAtMost(1f))
                out = androidx.core.graphics.ColorUtils.blendARGB(out, shaded, w)
            }
            // near-black detail (a black logo on a white tray) turns light, or it would disappear on the plate
            val k = if (drawn) 0f else neutral * (1f - smooth(0.12f, 0.32f, hsl[2]))
            out = androidx.core.graphics.ColorUtils.blendARGB(out, 0xFFE6E6E8.toInt(), k)
            fg[i] = (out and 0x00FFFFFF) or (a shl 24)
        }
        work.setPixels(fg, 0, size, 0, 0, size, size)
        return work
    }

    /**
     * Icon theme › Glass ([LOOK_IOS]): each app's own icon, its background layer lit from above (a touch lighter at
     * the top, darker at the foot), its foreground on top with white parts fading to [IOS_FADE] at the foot (the plate
     * shows through) over a faint shadow. Night ([night]): the foreground recoloured as for Dark icons ([darkGlyph]) on a
     * #333→#111 plate, lit at its top, darker at its foot, over a crisp dark shadow. Both get a subtle glass rim and no
     * One UI emboss. Games and legacy icons keep their own art under the rim. (Measured from Apple's iOS 26 image.)
     */
    fun createIos(src: Drawable, size: Int, night: Boolean, pkg: String?): Bitmap {
        val s = size.toFloat()
        val layers = blank(size)
        val c = Canvas(layers)
        val game = isGame(pkg)
        val plateLum: Float
        if (pkg in CHROME) {
            if (night) {
                c.drawPaint(Paint().apply {
                    shader = android.graphics.LinearGradient(0f, 0f, 0f, s, IOS_DARK_TOP, IOS_DARK_BOTTOM, Shader.TileMode.CLAMP)
                })
                drawChromeLogo(c, s / 2f, s / 2f, s * chromeLogoFraction() / 2f)
                plateLum = 0.15f
            } else if (IconShape.current == IconShape.CIRCLE) {
                // under the Circle shape, zoomed in as Default draws it: the logo is the whole icon, no white plate.
                // With Glass's finish, as for any app: the colours are the plate, lit from above; the white ring and the
                // blue centre are the symbol on top of them, with its soft shadow
                val r = s * reach(IconShape.CIRCLE)
                drawChromeLogo(c, s / 2f, s / 2f, r)
                plateLum = plateLuminance(layers)
                c.drawPaint(iosLight(s, plateLum))
                val glyph = blank(size)
                Canvas(glyph).apply {
                    // (clipped, not DST_IN: a blend mode only reaches the pixels the circle itself covers)
                    clipPath(Path().apply { addCircle(s / 2f, s / 2f, r * CHROME_RING, Path.Direction.CW) })
                    drawChromeLogo(this, s / 2f, s / 2f, r)
                }
                softShadow(c, glyph, size, 0.2f)
                c.drawBitmap(glyph, 0f, 0f, bitmapPaint)
                glyph.recycle()
            } else {
                // clean luminous white glass plate, logo scaled for the active shape, soft lift shadow (no One UI grey ring)
                c.drawColor(Color.WHITE)
                plateLum = 1f
                c.drawPaint(iosLight(s, plateLum))
                val r = s * chromeLogoFraction() / 2f
                val glyph = blank(size)
                drawChromeLogo(Canvas(glyph), s / 2f, s / 2f, r)
                softShadow(c, glyph, size, 0.10f)
                c.drawBitmap(glyph, 0f, 0f, bitmapPaint)
                glyph.recycle()
            }
        } else if (night && !game) {
            val glyph = darkGlyph(src, size)
            if (glyph != null) {
                c.drawPaint(Paint().apply {
                    shader = android.graphics.LinearGradient(0f, 0f, 0f, s, IOS_DARK_TOP, IOS_DARK_BOTTOM, Shader.TileMode.CLAMP)
                })
                iosDarkGlyph(c, glyph, size)
                plateLum = 0.15f
            } else {
                ownIcon(c, src, size)
                plateLum = plateLuminance(layers)
            }
        } else if (src is AdaptiveIconDrawable && !game) {
            plateLum = iosLayers(c, layers, src, size)
        } else {
            ownIcon(c, src, size)
            plateLum = plateLuminance(layers)
        }
        iosRim(c, size, night && !game, plateLum)
        return clip(layers, size)
    }

    /**
     * Icon theme › Puffy ([LOOK_PUFFY]): Clear Colour's symbol (the app's own colours, its plate cut away; Chrome drawn;
     * games' art keyed out), fitted to [Puffy.SYMBOL_SPAN] of the plate and drawn by [Puffy] as a glossy sticker on smoked
     * glass, over the blurred wallpaper Home draws under the icon. The same in light and dark mode. Art with no
     * background to take away shows whole, smaller, on the glass. [plate] false: the sticker alone (folder previews).
     */
    fun createPuffy(src: Drawable, size: Int, pkg: String?, plate: Boolean = true): Bitmap {
        val glyph = clearGlyph(src, size, pkg) ?: clearArt(src, size)
        if (glyph == null && !plate) error("no symbol to show alone")
        val fitted = blank(size)
        if (glyph != null) {
            val box = opaqueBounds(glyph)
            if (!box.isEmpty) {
                val k = (Puffy.SYMBOL_SPAN * size / max(box.width(), box.height())).coerceIn(0.8f, 1.45f)
                Canvas(fitted).apply {
                    translate(size / 2f, size / 2f)
                    scale(k, k)
                    translate(-box.exactCenterX(), -box.exactCenterY())
                    drawBitmap(glyph, 0f, 0f, bitmapPaint)
                }
            }
            glyph.recycle()
        }
        val n = size * size
        val px = IntArray(n)
        fitted.getPixels(px, 0, size, 0, 0, size, size)
        fitted.recycle()
        val shapeBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8)
        Canvas(shapeBmp).drawPath(maskPath(size.toFloat()), Paint(Paint.ANTI_ALIAS_FLAG))
        val sa = IntArray(n)
        shapeBmp.copy(Bitmap.Config.ARGB_8888, false).also { it.getPixels(sa, 0, size, 0, 0, size, size); it.recycle() }
        shapeBmp.recycle()
        val shape = FloatArray(n) { (sa[it] ushr 24) / 255f }
        val out = Puffy.render(px, shape, size, plate, iconShine)
        val layers = blank(size)
        layers.setPixels(out, 0, size, 0, 0, size, size)
        if (glyph == null && plate) {
            // nothing to puff up: the app's own icon, smaller, on the glass
            val own = blank(size)
            ownIcon(Canvas(own), src, size)
            val clipped = clip(own, size)
            val k = 0.66f
            Canvas(layers).drawBitmap(clipped, null, RectF(size * (1 - k) / 2f, size * (1 - k) / 2f, size * (1 + k) / 2f, size * (1 + k) / 2f), bitmapPaint)
            clipped.recycle()
        }
        return if (plate) clip(layers, size) else layers
    }

    /**
     * Icon theme › Liquid Silk ([LOOK_FLUID]): the app's own icon split into its plate colour and its symbol, drawn by
     * [Fluid]: the plate becomes the liquid waves (a gradient plate keeps its gradient, Instagram's), a white symbol
     * turns pearl white, and a symbol with colours or dark details of its own keeps them exactly as the app draws them
     * (Waze's own figure, Spotify's green). A white or near-white plate becomes the light plate with pastel waves in the
     * symbol's colours (Chrome, Photos, Gmail); a black one gets charcoal waves. Games and legacy icons: the art with
     * its background taken away ([clearArt]) on its background's colour; nothing usable: the app's own icon, smaller.
     */
    fun createFluid(src: Drawable, size: Int, pkg: String?): Bitmap {
        val n = size * size
        val s = size.toFloat()
        var glyph: Bitmap? = null
        var bg: IntArray? = null
        var forcePearl = false
        when {
            pkg in CHROME -> {
                glyph = blank(size).also { drawChromeLogo(Canvas(it), s / 2f, s / 2f, s * CLEAR_CHROME_RADIUS) }
                bg = IntArray(n) { Color.WHITE }
            }
            pkg in INSTAGRAM -> {
                glyph = blank(size).also { drawInstagramGlyph(Canvas(it), s / 2f, s / 2f, s * CLEAR_INSTAGRAM_SIZE) }
                // Instagram's own gradient, gold at the lower left to violet at the top right
                bg = IntArray(n) { i ->
                    val t = (((i % size) / s) + (1f - (i / size) / s)) / 2f
                    val stops = intArrayOf(0xFFFFC94D.toInt(), 0xFFFF6A2B.toInt(), 0xFFE52A78.toInt(), 0xFF7A3CF0.toInt())
                    val pos = floatArrayOf(0f, 0.3f, 0.62f, 1f)
                    var k = 0
                    while (k < 2 && t > pos[k + 1]) k++
                    androidx.core.graphics.ColorUtils.blendARGB(stops[k], stops[k + 1], ((t - pos[k]) / (pos[k + 1] - pos[k])).coerceIn(0f, 1f))
                }
                forcePearl = true
            }
            src is AdaptiveIconDrawable && src.foreground != null -> {
                val inset = (size * 0.25f).roundToInt()
                val bounds = Rect(-inset, -inset, size + inset, size + inset)
                val g = blank(size)
                src.foreground.bounds = bounds
                src.foreground.draw(Canvas(g))
                val px = IntArray(n)
                g.getPixels(px, 0, size, 0, 0, size, size)
                val plate = blank(size)
                src.background?.let { it.bounds = bounds; it.draw(Canvas(plate)) }
                val bp = IntArray(n)
                plate.getPixels(bp, 0, size, 0, 0, size, size)
                plate.recycle()
                if (!isGame(pkg)) {
                    // the plate showing through the symbol is cut out (as Clear Colour does), so only the symbol is left
                    val drawn = px.copyOf()
                    for (i in px.indices) {
                        val a = Color.alpha(px[i])
                        if (a == 0 || Color.alpha(bp[i]) < 128) continue
                        val k = smooth(0.06f, 0.16f, colorDistance(px[i], bp[i]))
                        if (k < 1f) px[i] = (px[i] and 0x00FFFFFF) or ((a * k).roundToInt() shl 24)
                    }
                    unmixEdges(px, drawn, bp, size)
                }
                if (coverage(px, size) in CLEAR_EMPTY..CLEAR_FULL_ART && averageColor(bp) != null) {
                    g.setPixels(px, 0, size, 0, 0, size, size)
                    glyph = g
                    // a see-through background layer: the colour it has where it is drawn
                    val avg = averageColor(bp)!!
                    bg = IntArray(n) { if (Color.alpha(bp[it]) >= 128) bp[it] or 0xFF000000.toInt() else avg }
                } else g.recycle()
            }
        }
        if (glyph == null) {
            // all art (a game, a legacy icon, a foreground filling the icon): the art without its background
            val own = blank(size)
            ownIcon(Canvas(own), src, size)
            val op = IntArray(n)
            own.getPixels(op, 0, size, 0, 0, size, size)
            own.recycle()
            val ring = ringMedian(op, size)
            bg = IntArray(n) { ring }
            glyph = clearArt(src, size)
        }
        // the plate colour, softened (a gradient stays, texture goes)
        val base = bg!!.let { b ->
            val r = Puffy.boxBlur(FloatArray(n) { Color.red(b[it]) / 255f }, size, s * 0.06f)
            val gg = Puffy.boxBlur(FloatArray(n) { Color.green(b[it]) / 255f }, size, s * 0.06f)
            val bb = Puffy.boxBlur(FloatArray(n) { Color.blue(b[it]) / 255f }, size, s * 0.06f)
            IntArray(n) { Color.rgb((r[it] * 255).roundToInt().coerceIn(0, 255), (gg[it] * 255).roundToInt().coerceIn(0, 255), (bb[it] * 255).roundToInt().coerceIn(0, 255)) }
        }
        var avg = averageColor(base) ?: Color.WHITE
        var kind = when {
            luminance(avg) > 0.80f && chroma(avg) < 0.20f -> Fluid.Kind.LIGHT
            luminance(avg) < 0.17f -> Fluid.Kind.DARK
            else -> Fluid.Kind.MONO
        }
        // one big badge of a single colour on a white plate (YT Music's red disc): the badge's colour becomes the
        // plate, and the white inside it (the ring and play mark, cut out with the white plate) the pearl symbol
        val g0 = glyph
        val bd = if (kind == Fluid.Kind.LIGHT && g0 != null && pkg !in CHROME) badge(g0, size) else null
        if (g0 != null && bd != null) {
            g0.recycle()
            glyph = bd.second
            avg = bd.first
            for (i in base.indices) base[i] = bd.first
            kind = Fluid.Kind.MONO
            forcePearl = true
        }
        // the symbol: pearl white if it is a white (or plain light) mark; its own colours if it has any, or dark details
        var light = 0f; var darkW = 0f; var colourW = 0f; var all = 0f
        val fitted = blank(size)
        var useOwn = false
        if (glyph != null) {
            val gp = IntArray(n)
            glyph.getPixels(gp, 0, size, 0, 0, size, size)
            for (p in gp) {
                val a = (p ushr 24) / 255f
                if (a < 0.5f) continue
                all += a
                val l = luminance(p); val ch = chroma(p)
                if (l > 0.70f && ch < 0.22f) light += a
                if (l < 0.30f) darkW += a
                if (ch > 0.25f) colourW += a
            }
            val pearl = forcePearl || (kind != Fluid.Kind.LIGHT && all > 0f &&
                light / all >= 0.75f && darkW / all < 0.06f && colourW / all < 0.12f)
            val box = opaqueBounds(glyph)
            if (!box.isEmpty) {
                val span = if (pearl) Fluid.SPAN_WHITE else Fluid.SPAN_ART
                val k = (span * size / max(box.width(), box.height())).coerceIn(0.8f, 1.45f)
                Canvas(fitted).apply {
                    translate(size / 2f, size / 2f)
                    scale(k, k)
                    translate(-box.exactCenterX(), -box.exactCenterY())
                    drawBitmap(glyph, 0f, 0f, bitmapPaint)
                }
            }
            glyph.recycle()
            useOwn = !pearl
        }
        val gpx = IntArray(n)
        fitted.getPixels(gpx, 0, size, 0, 0, size, size)
        fitted.recycle()
        val shapeBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8)
        Canvas(shapeBmp).drawPath(maskPath(s), Paint(Paint.ANTI_ALIAS_FLAG))
        val sa = IntArray(n)
        shapeBmp.copy(Bitmap.Config.ARGB_8888, false).also { it.getPixels(sa, 0, size, 0, 0, size, size); it.recycle() }
        shapeBmp.recycle()
        val shape = FloatArray(n) { (sa[it] ushr 24) / 255f }
        val pastels = if (kind == Fluid.Kind.LIGHT) Fluid.pastels(gpx) else intArrayOf(Color.WHITE)
        val out = Fluid.render(base, kind, pastels, gpx, !useOwn && all > 0f, shape, size, iconShine, (pkg ?: "").hashCode())
        val layers = blank(size)
        layers.setPixels(out, 0, size, 0, 0, size, size)
        if (all == 0f) {
            // nothing to show as a symbol: the app's own icon, smaller, on its colour's waves
            val own = blank(size)
            ownIcon(Canvas(own), src, size)
            val clipped = clip(own, size)
            val k = 0.66f
            Canvas(layers).drawBitmap(clipped, null, RectF(size * (1 - k) / 2f, size * (1 - k) / 2f, size * (1 + k) / 2f, size * (1 + k) / 2f), bitmapPaint)
            clipped.recycle()
        }
        return clip(layers, size)
    }

    /**
     * Icon theme › Quiet Current ([LOOK_QUIET_CURRENT]): plate-less single-hue icons following Concept 1 of
     * `mockups/google-ai-era-opus-mockups.html`:
     * - Chrome keeps the four brightened Google colours; Photos renders its warm orange-to-pink pinwheel.
     * - Apps with a coloured/dark plate and a monochrome symbol become sculpted two-plane silhouettes in the app's
     *   hue-shifted ramp with a glowing third colour in the overlap and a crisp white mark on top.
     * - Apps with a coloured silhouette on a light plate (YT Music, Messages, Feedii, Waze, YouTube, Maps, etc.) keep
     *   their own real silhouette as two overlapping planes with interior marks lifted into crisp white.
     * - Games keep their extracted character art plate-less over Quiet Current's soft shadow.
     */
    fun createQuietCurrent(src: Drawable, size: Int, pkg: String?): Bitmap {
        val n = size * size
        val s = size.toFloat()
        if (pkg in CHROME) return QuietCurrent.renderChrome(size, iconShine)
        if (pkg in PHOTOS) return QuietCurrent.renderPhotos(size, iconShine)
        if (pkg in INSTAGRAM) {
            val g = blank(size).also { drawInstagramGlyph(Canvas(it), s / 2f, s / 2f, s * CLEAR_INSTAGRAM_SIZE) }
            return QuietCurrent.renderPlateApp(g, QuietCurrent.HueRamp.MAGENTA, 0, size, iconShine).also { g.recycle() }
        }
        if (pkg in CAMERA) {
            val g = blank(size).also { drawCameraGlyph(Canvas(it), s) }
            return QuietCurrent.renderPlateApp(g, QuietCurrent.HueRamp.GRAPHITE, 1, size, iconShine).also { g.recycle() }
        }
        if (isGame(pkg)) {
            val art = clearGlyph(src, size, pkg) ?: clearArt(src, size)
            if (art != null) return QuietCurrent.wrapWithShadow(art, size)
            val own = blank(size).also { ownIcon(Canvas(it), src, size) }
            return QuietCurrent.wrapWithShadow(clip(own, size), size)
        }

        // Extract foreground glyph and plate colour from adaptive layers (or legacy fallback)
        var fgPx: IntArray? = null
        var bgAvg: Int? = null
        if (src is AdaptiveIconDrawable && src.foreground != null) {
            val inset = (size * 0.25f).roundToInt()
            val bounds = Rect(-inset, -inset, size + inset, size + inset)
            val gBmp = blank(size)
            src.foreground.bounds = bounds
            src.foreground.draw(Canvas(gBmp))
            val px = IntArray(n)
            gBmp.getPixels(px, 0, size, 0, 0, size, size)
            gBmp.recycle()

            val pBmp = blank(size)
            src.background?.let { it.bounds = bounds; it.draw(Canvas(pBmp)) }
            val bp = IntArray(n)
            pBmp.getPixels(bp, 0, size, 0, 0, size, size)
            pBmp.recycle()

            val drawn = px.copyOf()
            for (i in px.indices) {
                val a = Color.alpha(px[i])
                if (a == 0 || Color.alpha(bp[i]) < 128) continue
                val k = smooth(0.06f, 0.16f, colorDistance(px[i], bp[i]))
                if (k < 1f) px[i] = (px[i] and 0x00FFFFFF) or ((a * k).roundToInt() shl 24)
            }
            unmixEdges(px, drawn, bp, size)
            if (coverage(px, size) in CLEAR_EMPTY..CLEAR_FULL_ART) {
                fgPx = px
                bgAvg = averageColor(bp) ?: Color.WHITE
            }
        }
        if (fgPx == null) {
            val own = blank(size)
            ownIcon(Canvas(own), src, size)
            val op = IntArray(n)
            own.getPixels(op, 0, size, 0, 0, size, size)
            own.recycle()
            bgAvg = ringMedian(op, size)
            val art = clearArt(src, size)
            if (art != null) {
                val ap = IntArray(n)
                art.getPixels(ap, 0, size, 0, 0, size, size)
                art.recycle()
                fgPx = ap
            } else {
                val fallback = blank(size).also { ownIcon(Canvas(it), src, size) }
                return QuietCurrent.wrapWithShadow(clip(fallback, size), size)
            }
        }

        val px = fgPx
        val plateCol = bgAvg ?: Color.WHITE
        val isLightPlate = luminance(plateCol) > 0.78f && chroma(plateCol) < 0.20f
        val isDarkPlate = luminance(plateCol) < 0.18f && chroma(plateCol) < 0.20f
        val fgDominant = dominantChromaticColor(px)

        // Inspect foreground character: is it a light monochrome glyph or a coloured silhouette?
        var fgTotal = 0f; var fgChromatic = 0f
        for (p in px) {
            val a = (p ushr 24) / 255f
            if (a < 0.45f) continue
            fgTotal += a
            if (chroma(p) >= 0.22f) fgChromatic += a
        }
        val chromaticFg = fgTotal > 0f && (fgChromatic / fgTotal) >= 0.35f

        // Branch 1: Coloured or dark plate with a monochrome / light symbol (Instagram, T3, Muse, Ledgii, Split, Replay, etc.)
        if (!isLightPlate && !(isDarkPlate && chromaticFg)) {
            val brand = if (isDarkPlate && fgDominant != null) fgDominant else plateCol
            val ramp = QuietCurrent.pickRamp(brand)
            val gBmp = blank(size).also { it.setPixels(px, 0, size, 0, 0, size, size) }
            val variant = (pkg ?: "").hashCode()
            return QuietCurrent.renderPlateApp(gBmp, ramp, variant, size, iconShine).also { gBmp.recycle() }
        }

        // Branch 2: Light plate (or solid coloured silhouette on dark plate, e.g. Spotify)
        val ramp = if (fgDominant != null) QuietCurrent.pickRamp(fgDominant) else QuietCurrent.HueRamp.GRAPHITE

        // Flood-fill outside transparency so enclosed interior marks (YT Music ring, Feedii drop, Messages dots) stay inside the silhouette
        val solid = BooleanArray(n) { (px[it] ushr 24) >= 96 }
        val outside = BooleanArray(n)
        val queue = IntArray(n)
        var head = 0; var tail = 0
        fun push(i: Int) { if (!solid[i] && !outside[i]) { outside[i] = true; queue[tail++] = i } }
        for (k in 0 until size) {
            push(k); push((size - 1) * size + k); push(k * size); push(k * size + size - 1)
        }
        while (head < tail) {
            val i = queue[head++]
            val x = i % size; val y = i / size
            if (x > 0) push(i - 1)
            if (x < size - 1) push(i + 1)
            if (y > 0) push(i - size)
            if (y < size - 1) push(i + size)
        }

        // Build solid outer silhouette mask & count bounding box fill ratio
        val silPx = IntArray(n)
        var x0 = size; var y0 = size; var x1 = -1; var y1 = -1
        var silCount = 0
        for (i in 0 until n) {
            val a = if (outside[i]) (px[i] ushr 24) else 255
            if (a > 24) {
                silPx[i] = (a shl 24) or 0xFFFFFF
                if (a >= 128) {
                    silCount++
                    val x = i % size; val y = i / size
                    if (x < x0) x0 = x; if (x > x1) x1 = x
                    if (y < y0) y0 = y; if (y > y1) y1 = y
                }
            }
        }
        val boxArea = if (x1 >= x0 && y1 >= y0) (x1 - x0 + 1) * (y1 - y0 + 1) else 0
        val fillRatio = if (boxArea > 0) silCount.toFloat() / boxArea else 0f
        val totalCov = silCount.toFloat() / n

        // Super thin wireframe glyphs on white: place as crisp white mark on a sculpted two-plane silhouette
        if (totalCov < 0.06f || fillRatio < 0.18f) {
            val gBmp = blank(size).also { it.setPixels(px, 0, size, 0, 0, size, size) }
            return QuietCurrent.renderPlateApp(gBmp, ramp, (pkg ?: "").hashCode(), size, iconShine).also { gBmp.recycle() }
        }

        // Extract interior marks (transparent cutouts, enclosed bright white detail, or small dark facial detail like Waze)
        val markPx = IntArray(n)
        var darkInside = 0
        if (ramp != QuietCurrent.HueRamp.GRAPHITE) {
            for (i in 0 until n) {
                if (!outside[i] && (px[i] ushr 24) > 128 && luminance(px[i]) < 0.24f && chroma(px[i]) < 0.16f) darkInside++
            }
        }
        val keepDarkDetail = darkInside > 0 && darkInside < silCount * 0.18f
        var markCount = 0
        for (i in 0 until n) {
            if (outside[i]) continue
            val p = px[i]
            val a = p ushr 24
            val ma = when {
                a < 210 -> 255 - a
                luminance(p) > 0.80f && chroma(p) < 0.16f -> a
                keepDarkDetail && luminance(p) < 0.24f && chroma(p) < 0.16f -> a
                else -> 0
            }
            if (ma > 24) {
                markPx[i] = (ma shl 24) or 0xFFFFFF
                if (ma >= 128) markCount++
            }
        }

        val silBmp = blank(size).also { it.setPixels(silPx, 0, size, 0, 0, size, size) }
        val innerMark = if (markCount >= max(8, (silCount * 0.012f).roundToInt())) {
            blank(size).also { it.setPixels(markPx, 0, size, 0, 0, size, size) }
        } else null

        val result = QuietCurrent.renderSilhouetteApp(silBmp, innerMark, ramp, size, iconShine)
        silBmp.recycle()
        innerMark?.recycle()
        return result
    }

    /** Mode chromatic colour of [px] (weighted by alpha × chroma across 24 hue bins), or null if neutral. */
    private fun dominantChromaticColor(px: IntArray): Int? {
        val bins = FloatArray(24)
        val rSum = FloatArray(24); val gSum = FloatArray(24); val bSum = FloatArray(24)
        val hsl = FloatArray(3)
        var total = 0f
        for (p in px) {
            val a = (p ushr 24) / 255f
            if (a < 0.45f) continue
            val ch = chroma(p)
            if (ch < 0.16f) continue
            androidx.core.graphics.ColorUtils.colorToHSL(p or 0xFF000000.toInt(), hsl)
            val bin = ((hsl[0] / 15f).toInt() % 24 + 24) % 24
            val w = a * ch
            bins[bin] += w
            rSum[bin] += Color.red(p) * w
            gSum[bin] += Color.green(p) * w
            bSum[bin] += Color.blue(p) * w
            total += w
        }
        if (total < 4f) return null
        val best = bins.indices.maxByOrNull { bins[it] } ?: return null
        val w = bins[best]
        if (w <= 0f) return null
        return Color.rgb((rSum[best] / w).roundToInt().coerceIn(0, 255),
            (gSum[best] / w).roundToInt().coerceIn(0, 255),
            (bSum[best] / w).roundToInt().coerceIn(0, 255))
    }

    /**
     * Liquid Silk: when [glyph] is one big badge in a single colour (at least [BADGE_COVER] of the icon, nearly all one
     * hue), that colour and the badge's inside (its holes: what the white plate showed through) as a white symbol.
     */
    private fun badge(glyph: Bitmap, size: Int): Pair<Int, Bitmap>? {
        val n = size * size
        val px = IntArray(n)
        glyph.getPixels(px, 0, size, 0, 0, size, size)
        if (coverage(px, size) < BADGE_COVER) return null
        var w = 0f; var colourW = 0f
        val bins = FloatArray(24)
        var r = 0f; var g = 0f; var b = 0f
        val hsl = FloatArray(3)
        for (p in px) {
            val a = (p ushr 24) / 255f
            if (a < 0.5f) continue
            w += a
            if (chroma(p) < 0.25f) continue
            colourW += a
            androidx.core.graphics.ColorUtils.colorToHSL(p or 0xFF000000.toInt(), hsl)
            bins[(hsl[0] / 15f).toInt().coerceIn(0, 23)] += a
            r += Color.red(p) * a; g += Color.green(p) * a; b += Color.blue(p) * a
        }
        if (w == 0f || colourW / w < 0.85f) return null
        val top = bins.indices.maxByOrNull { bins[it] } ?: return null
        val near = bins[top] + bins[(top + 1) % 24] + bins[(top + 23) % 24]
        if (near / colourW < 0.9f) return null
        // the holes: transparent pixels the outside can't reach
        val solid = BooleanArray(n) { (px[it] ushr 24) >= 128 }
        val outside = BooleanArray(n)
        val stack = ArrayDeque<Int>()
        for (k in 0 until size) for (i in intArrayOf(k, (size - 1) * size + k, k * size, k * size + size - 1))
            if (!solid[i] && !outside[i]) { outside[i] = true; stack.addLast(i) }
        while (stack.isNotEmpty()) {
            val i = stack.removeLast()
            val x = i % size; val y = i / size
            for ((dx, dy) in arrayOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                val xx = x + dx; val yy = y + dy
                if (xx !in 0 until size || yy !in 0 until size) continue
                val j = yy * size + xx
                if (!solid[j] && !outside[j]) { outside[j] = true; stack.addLast(j) }
            }
        }
        val inner = IntArray(n) { i -> if (outside[i]) 0 else (((255 - (px[i] ushr 24)) shl 24) or 0xFFFFFF) }
        if (inner.count { (it ushr 24) > 128 } < n * 0.01f) return null
        val out = blank(size)
        out.setPixels(inner, 0, size, 0, 0, size, size)
        return Color.rgb((r / colourW).roundToInt(), (g / colourW).roundToInt(), (b / colourW).roundToInt()) to out
    }

    /** A Puffy app's folder preview (AppInfo.previewIcon): the sticker alone, the folder's glass being its plate. */
    fun puffyPreview(d: Drawable, size: Int, pkg: String?): Bitmap? = runCatching { createPuffy(d, size, pkg, plate = false) }.getOrNull()

    /**
     * Icon theme › Clear Colour ([LOOK_CLEAR_COLOUR]): each app's symbol in its own colours on clear frosted glass: a
     * veil in the Icon colour, [plateAlpha] opaque (Icons › Icon transparency, as Frosted's plate) and lighter toward
     * the foot, over the blurred wallpaper Home draws under the icon (IconView.plateGlass, as for Frosted), with a soft
     * lift under the symbol. Its edge is Default icons' contour (applyEmboss, Icons › Icon contour); 0.231's white rim
     * went in 0.234. The same in light and dark mode. Mockup A of
     * mockups/frosted-colour-2.html. Recolouring is in [clearGlyph].
     */
    fun createClearColour(src: Drawable, size: Int, pkg: String?, plateAlpha: Float = 1f): Bitmap {
        val s = size.toFloat()
        val layers = blank(size)
        val c = Canvas(layers)
        val veil = accent() and 0x00FFFFFF
        val top = plateAlpha.coerceIn(0f, 1f)
        fun at(a: Float) = veil or ((a * 255).roundToInt() shl 24)
        c.drawPaint(Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, 0f, s, at(top), at(top * CLEAR_VEIL_FOOT), Shader.TileMode.CLAMP)
        })
        // a soft glow along the top edge, as light catching the glass
        c.drawPaint(Paint().apply {
            shader = android.graphics.RadialGradient(s / 2f, 0f, s * 0.75f, intArrayOf(CLEAR_GLOW, 0x00FFFFFF), null, Shader.TileMode.CLAMP)
        })
        val glyph = clearGlyph(src, size, pkg) ?: clearArt(src, size) ?: run {
            // art with no background to take away (a photo, a busy scene): its own icon, whole
            layers.eraseColor(Color.TRANSPARENT)
            ownIcon(c, src, size)
            applyEmboss(c, size)
            return clip(layers, size)
        }
        invertDarkGlyph(glyph, pkg)
        clearSheen(glyph)
        softShadow(c, glyph, size, CLEAR_SHADOW)
        symbolEdge(c, glyph, size)
        c.drawBitmap(glyph, 0f, 0f, bitmapPaint)
        glyph.recycle()
        // Icon contour: the same edge as Default icons (One UI's emboss), not 0.231's white rim (user, 0.242)
        applyEmboss(c, size)
        return clip(layers, size)
    }

    /**
     * Clear Colour's cut edges: a pixel near a cut-out part ([UNMIX_CUT] or less left) that is a blend of the plate and
     * the art beside it (on the line between the plate's colour and the strongest solid colour within a few pixels)
     * becomes that art colour, as see-through as it was near the plate. Unlike unblendEdges it looks a few pixels
     * round, not one: a white mark on red, scaled down, blends over 2–3 pixels, and the inner ones stayed pale (user,
     * 0.239: dotted white outlines round YT Music's ring and Skipii's mark). Checked on YT Music's own layers.
     */
    private fun unmixEdges(px: IntArray, drawn: IntArray, bg: IntArray, size: Int) {
        val r = max(2, size / 64)
        val keyed = px.copyOf()
        for (y in 0 until size) for (x in 0 until size) {
            val i = y * size + x
            val a = Color.alpha(drawn[i])
            if (a == 0 || Color.alpha(bg[i]) < 128 || Color.alpha(keyed[i]) == 0) continue
            val p = drawn[i]
            val b = bg[i]
            val d = colorDistance(p, b)
            var cut = false
            var best = -1
            var bestD = 0f
            for (yy in max(0, y - r)..minOf(size - 1, y + r)) for (xx in max(0, x - r)..minOf(size - 1, x + r)) {
                val j = yy * size + xx
                if (Color.alpha(keyed[j]) < UNMIX_CUT) { cut = true; continue }
                if (Color.alpha(drawn[j]) > 200) { val dj = colorDistance(drawn[j], b); if (dj > bestD) { bestD = dj; best = j } }
            }
            if (!cut || best < 0 || bestD < d + 0.08f) continue
            val f = drawn[best]
            val fr = (Color.red(f) - Color.red(b)).toFloat()
            val fg = (Color.green(f) - Color.green(b)).toFloat()
            val fb = (Color.blue(f) - Color.blue(b)).toFloat()
            val pr = (Color.red(p) - Color.red(b)).toFloat()
            val pg = (Color.green(p) - Color.green(b)).toFloat()
            val pb = (Color.blue(p) - Color.blue(b)).toFloat()
            val len2 = fr * fr + fg * fg + fb * fb
            if (len2 < 1f) continue
            val t = ((pr * fr + pg * fg + pb * fb) / len2).coerceIn(0f, 1f)
            val er = pr - t * fr; val eg = pg - t * fg; val eb = pb - t * fb
            // well off that line: detail of its own, not a blend
            if (kotlin.math.sqrt(er * er + eg * eg + eb * eb) / 441.7f > 0.12f) continue
            px[i] = (f and 0x00FFFFFF) or ((a * t).roundToInt() shl 24)
        }
    }

    /**
     * Clear Colour ([CLEAR_KEEP_INSIDE]): the cut-out parts walled in by the symbol's solid art (Calendar's date)
     * get back the icon as drawn, its foreground over its own plate, so they show filled, not as glass. Cut-out parts
     * joined to the icon's edge (through anything short of solid) stay glass, as does the symbol's own soft outer edge.
     */
    private fun fillEnclosed(px: IntArray, drawn: IntArray, bg: IntArray, size: Int) {
        val n = size * size
        val open = BooleanArray(n)
        val stack = IntArray(n)
        var top = 0
        fun push(i: Int) { if (!open[i] && Color.alpha(px[i]) < 250) { open[i] = true; stack[top++] = i } }
        for (k in 0 until size) { push(k); push((size - 1) * size + k); push(k * size); push(k * size + size - 1) }
        while (top > 0) {
            val i = stack[--top]
            val x = i % size
            val y = i / size
            if (x > 0) push(i - 1)
            if (x < size - 1) push(i + 1)
            if (y > 0) push(i - size)
            if (y < size - 1) push(i + size)
        }
        for (i in 0 until n) {
            if (open[i] || Color.alpha(px[i]) == 255) continue
            val b = bg[i]
            val f = drawn[i]
            val fa = Color.alpha(f) / 255f
            val ba = Color.alpha(b) / 255f * (1f - fa)
            val a = fa + ba
            if (a <= 0f) continue
            fun ch(fc: Int, bc: Int) = ((fc * fa + bc * ba) / a).roundToInt().coerceIn(0, 255)
            px[i] = Color.argb((a * 255).roundToInt(), ch(Color.red(f), Color.red(b)), ch(Color.green(f), Color.green(b)), ch(Color.blue(f), Color.blue(b)))
        }
    }

    /**
     * Inverts predominantly black / near-black Clear Colour / Minimal Colour symbols (Threads, Code Chat, X, GitHub)
     * into Instagram's frosted white ([CLEAR_FROST_WHITE], #CCFFFFFF) via [invertDarkClearPixels]. Leaves the
     * hand-drawn graphite [CAMERA] glyph untouched.
     */
    private fun invertDarkGlyph(glyph: Bitmap, pkg: String?) {
        if (pkg in CAMERA) return
        val box = opaqueBounds(glyph)
        if (box.isEmpty) return
        val w = box.width()
        val h = box.height()
        val px = IntArray(w * h)
        glyph.getPixels(px, 0, w, box.left, box.top, w, h)
        if (invertDarkClearPixels(px)) glyph.setPixels(px, 0, w, box.left, box.top, w, h)
    }

    /**
     * Light from above on a Clear Colour symbol: a white sheen over its top, gone by about 60 % of the way down. Off with
     * Icon contour. A mostly black symbol (GitHub, T3, X, Threads) gets [CLEAR_SHEEN_DARK] of it: on black the full
     * sheen read as a grey top (user, 0.275: "it brightens the top that much").
     */
    private fun clearSheen(glyph: Bitmap) {
        if (!iconShine) return
        val box = opaqueBounds(glyph)
        if (box.isEmpty) return
        val k = 1f - (1f - CLEAR_SHEEN_DARK) * smooth(0.35f, 0.7f, darkShare(glyph, box))
        val a = ((CLEAR_SHEEN ushr 24) * k).roundToInt().coerceIn(0, 255)
        Canvas(glyph).drawPaint(Paint().apply {
            shader = android.graphics.LinearGradient(0f, box.top.toFloat(), 0f, box.top + box.height() * 0.6f,
                (a shl 24) or 0x00FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        })
    }

    /** The share (0–1, by opacity) of [glyph] inside [box] that is black or near-black grey. */
    private fun darkShare(glyph: Bitmap, box: Rect): Float {
        val w = box.width()
        val px = IntArray(w * box.height())
        glyph.getPixels(px, 0, w, box.left, box.top, w, box.height())
        var dark = 0f
        var all = 0f
        for (p in px) {
            val a = (p ushr 24) / 255f
            if (a < 0.05f) continue
            all += a
            dark += a * (1f - smooth(0.16f, 0.32f, luminance(p))) * (1f - smooth(0.1f, 0.2f, chroma(p)))
        }
        return if (all > 0f) dark / all else 0f
    }

    /**
     * Subtle raised-acrylic catchlight along the top edge of bold red/purple Clear Colour glyphs (mockup I): the glyph
     * minus a softly blurred copy of itself nudged down leaves a crisp white rim along upward-facing contours.
     */
    private fun clearTopBevel(glyph: Bitmap, size: Int) {
        if (!iconShine) return
        val dy = max(1f, size * 0.015f)
        val offset = IntArray(2)
        val shifted = glyph.extractAlpha(Paint().apply { maskFilter = blur(max(0.5f, size * 0.004f)) }, offset)
        val bevel = blank(size)
        Canvas(bevel).apply {
            drawBitmap(glyph, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = android.graphics.PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
            })
            drawBitmap(shifted, offset[0].toFloat(), offset[1] + dy, Paint(Paint.FILTER_BITMAP_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            })
        }
        shifted.recycle()
        Canvas(glyph).drawBitmap(bevel, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (255 * CLEAR_RP_BEVEL).roundToInt()
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        })
        bevel.recycle()
    }

    /** How strongly [p] sits in the bold red / purple / magenta band (0–1, smooth shoulders for gradients). */
    private fun redPurpleWeight(p: Int, hsl: FloatArray): Float {
        val ch = chroma(p)
        if (ch <= 0.22f) return 0f
        androidx.core.graphics.ColorUtils.colorToHSL(p, hsl)
        val h = hsl[0]
        val hw = when {
            h >= 272f || h <= 12f -> 1f
            h > 252f -> smooth(252f, 272f, h)
            h < 28f -> 1f - smooth(12f, 28f, h)
            else -> 0f
        }
        return if (hw <= 0f) 0f else hw * smooth(0.22f, 0.42f, ch)
    }

    /** Alpha-weighted share of [px] that falls in the bold red / purple band. */
    private fun redPurpleShare(px: IntArray): Float {
        val hsl = FloatArray(3)
        var total = 0f
        var rp = 0f
        for (p in px) {
            val a = (p ushr 24) / 255f
            if (a <= 0.05f) continue
            total += a
            rp += a * redPurpleWeight(p, hsl)
        }
        return if (total > 0f) rp / total else 0f
    }

    /** How strongly [p] sits in the warm red / crimson band of a multicolor icon (0–1, smooth shoulders). */
    private fun redSegmentWeight(p: Int, hsl: FloatArray): Float {
        val ch = chroma(p)
        if (ch <= 0.22f) return 0f
        androidx.core.graphics.ColorUtils.colorToHSL(p, hsl)
        val h = hsl[0]
        val hw = when {
            h >= 340f || h <= 14f -> 1f
            h > 315f -> smooth(315f, 340f, h)
            h < 28f -> 1f - smooth(14f, 28f, h)
            else -> 0f
        }
        return if (hw <= 0f) 0f else hw * smooth(0.22f, 0.42f, ch)
    }

    /**
     * Mockup J red-segment polish for multicolor Clear Colour icons (Photos, Chrome, Gmail, Drive, etc.): applies
     * Option I's cool cherry-crimson shift and gentle dark-crimson lift only to red/crimson pixels, leaving yellow,
     * green, blue, and neutral parts untouched, with a subtle top catchlight along red top edges when [iconShine] is on.
     */
    private fun coolShiftRedSegment(px: IntArray, size: Int) {
        val hsl = FloatArray(3)
        val out = FloatArray(3)
        val alphaRow = if (iconShine) IntArray(px.size) { px[it] ushr 24 } else null
        val step = max(1, (size * 0.014f).roundToInt())
        for (i in px.indices) {
            val p = px[i]
            val a = p ushr 24
            if (a == 0) continue
            val rw = redSegmentWeight(p, hsl)
            if (rw <= 0f) continue
            val h = hsl[0]
            val s = hsl[1]
            val l = hsl[2]
            val hNew = (h - 7f + 360f) % 360f
            val sNew = (s * 1.08f).coerceIn(0f, 1f)
            val lNew = if (l < 0.44f) (l + 0.09f).coerceIn(0.44f, 0.52f) else (l - 0.02f).coerceIn(0.46f, 0.54f)
            out[0] = hNew; out[1] = sNew; out[2] = lNew
            val shifted = androidx.core.graphics.ColorUtils.HSLToColor(out)
            var rgb = androidx.core.graphics.ColorUtils.blendARGB(p or 0xFF000000.toInt(), shifted, rw)
            if (alphaRow != null) {
                val y = i / size
                val above = if (y >= step) alphaRow[i - step * size] else 0
                val bevel = ((a - above) / 255f).coerceIn(0f, 1f) * 0.28f * rw
                if (bevel > 0.005f) rgb = androidx.core.graphics.ColorUtils.blendARGB(rgb, Color.WHITE, bevel)
            }
            px[i] = (a shl 24) or (rgb and 0x00FFFFFF)
        }
    }

    /**
     * Mockup I cool-hue split for bold red & purple glyphs on Clear Colour glass: nudges warm reds cooler into crisp
     * cherry-crimson and deep purples/magentas cooler & brighter into electric violet-fuchsia so they separate from
     * warm/mid-tone glass without altering the glass plate itself.
     */
    private fun coolShiftRedPurple(px: IntArray, plain: Boolean) {
        val hsl = FloatArray(3)
        val out = FloatArray(3)
        fun hslToColor(h: Float, s: Float, l: Float): Int { out[0] = h; out[1] = s; out[2] = l; return androidx.core.graphics.ColorUtils.HSLToColor(out) }
        for (i in px.indices) {
            val p = px[i]
            val a = p ushr 24
            if (a == 0) continue
            val w = redPurpleWeight(p, hsl)
            val h = hsl[0]
            val s = hsl[1]
            val l = hsl[2]
            if (w <= 0f) {
                // Keep warm amber/gold tail of gradients (Instagram) slightly lifted so it flows smoothly
                if (plain && h in 28f..62f && chroma(p) > 0.25f) {
                    val boosted = hslToColor(h, (s * 1.12f).coerceIn(0f, 1f), (l + 0.08f).coerceIn(0.58f, 0.76f))
                    px[i] = (a shl 24) or (boosted and 0x00FFFFFF)
                }
                continue
            }
            val shifted = if (!plain) {
                // Solid/colourful red & purple shapes (YT Music, Skipii): crisp -5° cherry-crimson split
                val hNew = (h - 5f + 360f) % 360f
                val sNew = (s * 1.05f).coerceIn(0f, 1f)
                val lNew = if (h >= 330f || h <= 22f) (l - 0.03f).coerceIn(0.44f, 0.50f) else (l + 0.08f).coerceIn(0.46f, 0.66f)
                hslToColor(hNew, sNew, lNew)
            } else {
                // Recoloured thin/gradient glyphs (Instagram, Twitch): electric violet / cherry-pink lift
                val hNew = if (h >= 252f) (h - 18f + 360f) % 360f else (h - 10f + 360f) % 360f
                val sNew = (s * 1.18f).coerceIn(0f, 1f)
                val lNew = if (h >= 252f) (l + 0.16f).coerceIn(0.54f, 0.72f) else (l + 0.14f).coerceIn(0.56f, 0.72f)
                hslToColor(hNew, sNew, lNew)
            }
            val blended = androidx.core.graphics.ColorUtils.blendARGB(p or 0xFF000000.toInt(), shifted, w)
            px[i] = (a shl 24) or (blended and 0x00FFFFFF)
        }
    }

    /**
     * Mockup I frosted cutout infill: for bold red/purple icons whose walled-in interior marks were originally white
     * (YT Music's ring & play triangle, Skipii's >>), fill those enclosed cutouts with [CLEAR_FROST_INFILL] translucent
     * white frost instead of letting mid-tone glass swallow them.
     */
    private fun fillEnclosedFrost(px: IntArray, bg: IntArray, size: Int) {
        val n = size * size
        val open = BooleanArray(n)
        val stack = IntArray(n)
        var top = 0
        fun push(i: Int) { if (!open[i] && Color.alpha(px[i]) < 250) { open[i] = true; stack[top++] = i } }
        for (k in 0 until size) { push(k); push((size - 1) * size + k); push(k * size); push(k * size + size - 1) }
        while (top > 0) {
            val i = stack[--top]
            val x = i % size
            val y = i / size
            if (x > 0) push(i - 1)
            if (x < size - 1) push(i + 1)
            if (y > 0) push(i - size)
            if (y < size - 1) push(i + size)
        }
        for (i in 0 until n) {
            if (open[i] || Color.alpha(px[i]) == 255) continue
            val b = bg[i]
            // Only frost cutouts where the original plate showing through was light & neutral (white marks)
            if (Color.alpha(b) < 128 || luminance(b) <= 0.72f || chroma(b) >= 0.20f) continue
            val p = px[i]
            val fa = Color.alpha(p) / 255f
            val ba = CLEAR_FROST_INFILL * (1f - fa)
            val a = fa + ba
            if (a <= 0f) continue
            fun ch(fc: Int) = ((fc * fa + 255f * ba) / a).roundToInt().coerceIn(0, 255)
            px[i] = Color.argb((a * 255f).roundToInt().coerceIn(0, 255), ch(Color.red(p)), ch(Color.green(p)), ch(Color.blue(p)))
        }
    }

    /**
     * Icon theme › Minimal Colour ([LOOK_MINIMAL_COLOUR]): Clear Colour's symbol on its own, the app's own colours with
     * no plate or glass, over Minimal's soft shadow (user, 0.235: "just the inner icon of the frosted coloured icons").
     * Art with no background to take away shows whole, as in Clear Colour.
     */
    fun createMinimalColour(src: Drawable, size: Int, pkg: String?, edge: Boolean = false): Bitmap {
        val glyph = clearGlyph(src, size, pkg) ?: clearArt(src, size) ?: run {
            val layers = blank(size)
            ownIcon(Canvas(layers), src, size)
            return clip(layers, size)
        }
        invertDarkGlyph(glyph, pkg)
        clearSheen(glyph)
        return minimal(glyph, size, edge)
    }

    /**
     * A Clear Colour app's folder preview (AppInfo.previewIcon): Minimal Colour's symbol with Clear Colour's fine edge,
     * as on Home; whatever homeIcon gives for Minimal Colour if that fails.
     */
    fun clearPreview(d: Drawable, size: Int, night: Boolean, themeAll: Boolean, pkg: String?, lookMode: String): Bitmap =
        runCatching { createMinimalColour(d, size, pkg, edge = true) }.getOrNull()
            ?: homeIcon(d, size, night, true, themeAll, 1f, false, pkg, false, LOOK_MINIMAL_COLOUR, lookMode).first

    /**
     * Clear Colour's symbol, on transparent:
     * - Chrome: its logo, drawn ([drawChromeLogo]).
     * - An adaptive icon's foreground, with the parts that match its own plate cut out (they were the plate showing
     *   through: YT Music's ring, WhatsApp's handset), so the glass shows there instead.
     * - What's left keeps its colours when it has some (Photos, Gmail). A white, grey or black symbol takes its plate's
     *   colours instead (gradients included, as Instagram's), white parts in the plate's colour and dark parts in a deep
     *   shade of it (Waze's outline and face). A plate too light to read on glass leaves the symbol as it is.
     * - null for games, legacy icons and foregrounds that still fill the whole icon once the plate's colour is cut out
     *   (Skipii's foreground repeats its white plate, so it's cut away and its red mark is left): [clearArt] takes
     *   those. A small tile of the icon on the glass looked wrong (user, 0.231: Skipii, Monopoly GO).
     */
    private fun clearGlyph(src: Drawable, size: Int, pkg: String?): Bitmap? {
        val s = size.toFloat()
        val glyph = blank(size)
        val g = Canvas(glyph)
        if (pkg in CHROME) {
            val r = if (IconShape.current == IconShape.SQUARE) s * chromeLogoFraction() / 2f else s * CLEAR_CHROME_RADIUS
            drawChromeLogo(g, s / 2f, s / 2f, r)
            val px = IntArray(size * size)
            glyph.getPixels(px, 0, size, 0, 0, size, size)
            coolShiftRedSegment(px, size)
            glyph.setPixels(px, 0, size, 0, 0, size, size)
            return glyph
        }
        if (pkg in INSTAGRAM) {
            val igSize = if (IconShape.current == IconShape.SQUARE) CLEAR_INSTAGRAM_SIZE * SQUARE_ZOOM_TARGET else CLEAR_INSTAGRAM_SIZE
            drawInstagramGlyph(g, s / 2f, s / 2f, s * igSize, orchidGradient = !clearInstagramWhite)
            return glyph
        }
        if (pkg in CAMERA) {
            drawCameraGlyph(g, s)
            return glyph
        }
        val d = src as? AdaptiveIconDrawable
        val fg = d?.foreground
        if (d != null && fg != null) {
            val bounds = adaptiveLayerBounds(size, squareZoom(fg))
            fg.bounds = bounds
            fg.draw(g)
            val px = IntArray(size * size)
            glyph.getPixels(px, 0, size, 0, 0, size, size)
            if (isGame(pkg)) {
                // a game's layers already split its art from its background: the art alone, exactly as drawn, with
                // no colour matching that could take its shading (user, 0.240: Mr. Monopoly's ear and cheek were
                // eaten by the red key). Art that fills the icon goes to clearArt
                if (coverage(px, size) in CLEAR_EMPTY..CLEAR_FULL_ART) return glyph
                glyph.recycle()
                return null
            }
            val plate = blank(size)
            d.background?.let { it.bounds = bounds; it.draw(Canvas(plate)) }
            val bg = IntArray(size * size)
            plate.getPixels(bg, 0, size, 0, 0, size, size)
            plate.recycle()
            // the plate showing through the symbol: cut out, then the antialiased edge pixels unmixed from the plate's
            // colour ([unmixEdges]), so no pale ring of it is left round the art (user, 0.239: white outlines peeking
            // round YT Music's and Skipii's red marks). Not keyOutBackground: its speck pass also takes thin lines
            // between cut areas, and its unblend looks only a pixel round
            val drawn = px.copyOf()
            for (i in px.indices) {
                val a = Color.alpha(px[i])
                if (a == 0 || Color.alpha(bg[i]) < 128) continue
                val k = smooth(0.06f, 0.16f, colorDistance(px[i], bg[i]))
                if (k < 1f) px[i] = (px[i] and 0x00FFFFFF) or ((a * k).roundToInt() shl 24)
            }
            unmixEdges(px, drawn, bg, size)
            if (pkg in CLEAR_KEEP_INSIDE) fillEnclosed(px, drawn, bg, size)
            // nothing left (the symbol was all plate colour) shows the icon whole too
            if (coverage(px, size) in CLEAR_EMPTY..CLEAR_FULL_ART) {
                var weight = 0f
                var colour = 0f
                for (p in px) {
                    val a = (p ushr 24) / 255f
                    weight += a
                    if (chroma(p) > CLEAR_COLOURFUL_CHROMA) colour += a
                }
                val plateColour = averageColor(bg)
                val plain = weight > 0f && colour / weight < CLEAR_COLOURFUL_SHARE
                if (plain && plateColour != null && luminance(plateColour) < CLEAR_FILL_MAX_LUMINANCE) {
                    for (i in px.indices) {
                        val p = px[i]
                        if (p ushr 24 == 0) continue
                        val b = bg[i].takeIf { it ushr 24 > 0 } ?: plateColour
                        val k = CLEAR_DEEP + (1f - CLEAR_DEEP) * luminance(p)
                        px[i] = (p and 0xFF000000.toInt()) or
                            ((Color.red(b) * k).roundToInt() shl 16) or ((Color.green(b) * k).roundToInt() shl 8) or (Color.blue(b) * k).roundToInt()
                    }
                }
                val boldRedPurple = redPurpleShare(px) >= CLEAR_RP_SHARE
                if (boldRedPurple) {
                    coolShiftRedPurple(px, plain)
                    if (!plain && pkg !in CLEAR_KEEP_INSIDE) fillEnclosedFrost(px, bg, size)
                } else if (!plain) {
                    coolShiftRedSegment(px, size)
                }
                glyph.setPixels(px, 0, size, 0, 0, size, size)
                if (boldRedPurple) clearTopBevel(glyph, size)
                return glyph
            }
        }
        glyph.recycle()
        return null
    }

    /**
     * Clear Colour for an icon that is all art (a game, a legacy icon, a foreground that fills the icon): its own icon
     * with the background around the art taken away, so the glass shows there and the art sits on it in its own
     * colours (user, 0.233: "Monopoly can have the red background be frosted"). The background is the colour most of
     * the icon's outer ring has: a hue for a coloured one, matched by hue so a gradient goes too (Monopoly GO's red
     * runs from orange-red to deep red) and as strong a colour (his skin is a near hue, but paler); otherwise a colour
     * (a white tray). Checked on Monopoly GO's Play Store icon with a port of this. Only background joined to the edge goes
     * (a flood fill inward), so the same colour inside the art stays (Mr. Monopoly's nose and mouth). The art's own
     * edge is softened by how far each pixel's colour is from the background beside it. Null if too little or too much
     * comes away.
     */
    private fun clearArt(src: Drawable, size: Int): Bitmap? {
        val n = size * size
        val work = blank(size)
        ownIcon(Canvas(work), src, size)
        val px = IntArray(n)
        work.getPixels(px, 0, size, 0, 0, size, size)
        val h = size / 2f
        val hsl = FloatArray(3)
        // the outer ring: its hues (coloured pixels only), and all of it for a neutral background
        val bins = FloatArray(24)
        val ring = ArrayList<Int>()
        var coloured = 0
        for (y in 0 until size) for (x in 0 until size) {
            val d = kotlin.math.hypot(x - h, y - h) / size
            if (d < ART_RING_IN || d > ART_RING_OUT) continue
            val p = px[y * size + x]
            ring += p
            if (chroma(p) > ART_CHROMA) {
                androidx.core.graphics.ColorUtils.colorToHSL(p, hsl)
                bins[(hsl[0] / 15f).toInt().coerceIn(0, 23)] += 1f
                coloured++
            }
        }
        if (ring.isEmpty()) { work.recycle(); return null }
        var keyHue = -1f
        var keyChroma = 0f
        var keyColour = 0
        if (coloured > ring.size * ART_COLOURED_RING) {
            // the busiest hue, with its neighbours (a hue near a bin's edge splits between two)
            val top = bins.indices.maxBy { bins[it] + 0.5f * (bins[(it + 23) % 24] + bins[(it + 1) % 24]) }
            val centre = top * 15f + 7.5f
            // the background is the ring's strongest colour: only the most saturated [ART_KEY_SHARE] of that hue
            // family sets its hue and strength. Averaging all of it took in art of a near hue: on the user's phone
            // Monopoly GO's icon is zoomed in, its ring mostly Mr. Monopoly, so his skin pulled the key off the red
            // and his ear was keyed out with it (0.241; found on a screenshot of the icon in Default)
            val family = ArrayList<Pair<Float, Float>>()
            for (p in ring) {
                val ch = chroma(p)
                if (ch <= ART_CHROMA) continue
                androidx.core.graphics.ColorUtils.colorToHSL(p, hsl)
                if (hueGap(hsl[0], centre) <= 22.5f) family += hsl[0] to ch
            }
            family.sortByDescending { it.second }
            val strongest = family.subList(0, maxOf(1, (family.size * ART_KEY_SHARE).toInt()).coerceAtMost(family.size))
            var sx = 0.0; var sy = 0.0; var cs = 0f
            for ((hue, ch) in strongest) {
                sx += kotlin.math.cos(Math.toRadians(hue.toDouble())); sy += kotlin.math.sin(Math.toRadians(hue.toDouble())); cs += ch
            }
            keyHue = ((Math.toDegrees(kotlin.math.atan2(sy, sx)) + 360.0) % 360.0).toFloat()
            // how strong the background's colour is: art of a near hue but weaker colour stays (Mr. Monopoly's shaded skin)
            keyChroma = if (strongest.isNotEmpty()) cs / strongest.size else ART_CHROMA
        } else keyColour = ringMedian(px, size)
        // 0 for the background, 1 for art
        fun art(p: Int): Float = if (keyHue >= 0f) {
            androidx.core.graphics.ColorUtils.colorToHSL(p, hsl)
            max(smooth(ART_HUE_NEAR, ART_HUE_FAR, hueGap(hsl[0], keyHue)), 1f - smooth(keyChroma * ART_WEAK, keyChroma * ART_STRONG, chroma(p)))
        } else smooth(ART_DIST_NEAR, ART_DIST_FAR, colorDistance(p, keyColour))
        val away = FloatArray(n) { art(px[it]) }
        val cleared = BooleanArray(n)
        val queue = ArrayDeque<Int>()
        for (y in 0 until size) for (x in 0 until size) {
            val i = y * size + x
            if (kotlin.math.hypot(x - h, y - h) / size >= ART_RING_IN && away[i] < ART_SEED) { cleared[i] = true; queue.add(i) }
        }
        val nb = IntArray(4)
        while (queue.isNotEmpty()) {
            val i = queue.removeFirst()
            val x = i % size
            neighbours(nb, i, x, size)
            for (j in nb) {
                if (j < 0 || j >= n || cleared[j] || away[j] >= ART_PROP || colorDistance(px[i], px[j]) >= ART_STEP) continue
                cleared[j] = true; queue.add(j)
            }
        }
        // the art's edge: as see-through as it is close in colour to the background beside it (an antialiased pixel
        // half background goes half; the art's own colours stay solid)
        val src = px.copyOf()
        for (i in 0 until n) {
            if (cleared[i]) { px[i] = 0; continue }
            val x = i % size
            var near = 1f
            neighbours(nb, i, x, size)
            for (j in nb) {
                if (j >= 0 && j < n && cleared[j]) near = minOf(near, colorDistance(src[i], src[j]))
            }
            if (near < 1f) px[i] = (src[i] and 0x00FFFFFF) or ((Color.alpha(src[i]) * smooth(0.04f, 0.25f, near)).roundToInt() shl 24)
        }
        val cover = coverage(px, size)
        if (cover < ART_MIN || cover > ART_MAX) { work.recycle(); return null }
        work.setPixels(px, 0, size, 0, 0, size, size)
        return work
    }

    /** [i]'s four neighbours in a [size]-wide grid (x = its column) into [out]: left, right, up, down; −1 past a side edge. */
    private fun neighbours(out: IntArray, i: Int, x: Int, size: Int) {
        out[0] = if (x > 0) i - 1 else -1; out[1] = if (x < size - 1) i + 1 else -1; out[2] = i - size; out[3] = i + size
    }

    /** How far apart two hues are, 0–180°. */
    private fun hueGap(a: Float, b: Float): Float = kotlin.math.abs(((a - b) % 360f + 540f) % 360f - 180f)

    /** How far [shape]'s outline reaches from the icon's centre at its farthest, as a share of the icon (a hair over). */
    private fun reach(shape: String): Float = reaches.getOrPut(shape) {
        val m = android.graphics.PathMeasure(IconShape.path(100f, shape), true)
        val pos = FloatArray(2)
        var far = 0f
        var d = 0f
        while (d <= m.length) {
            m.getPosTan(d, pos, null)
            far = max(far, kotlin.math.hypot(pos[0] - 50f, pos[1] - 50f))
            d += 0.5f
        }
        far / 100f + 0.005f
    }
    private val reaches = java.util.concurrent.ConcurrentHashMap<String, Float>()

    /**
     * Glass's light on a plate: subtle top lift and bottom depth scaled by [plateLum] via [iosPlateLightAlphas],
     * so coloured plates keep glass depth while white plates stay crisp and luminous instead of turning grey.
     */
    private fun iosLight(s: Float, plateLum: Float) = Paint().apply {
        val (topA, botA) = iosPlateLightAlphas(plateLum)
        val topWhite = ((topA * 255).roundToInt().coerceIn(0, 255) shl 24) or 0x00FFFFFF
        val botBlack = (botA * 255).roundToInt().coerceIn(0, 255) shl 24
        shader = android.graphics.LinearGradient(
            0f, 0f, 0f, s,
            intArrayOf(topWhite, 0x00FFFFFF, 0x00000000, botBlack),
            floatArrayOf(0f, 0.42f, 0.58f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    private fun ownIcon(c: Canvas, src: Drawable, size: Int) {
        if (src is AdaptiveIconDrawable) drawAdaptive(c, src, size) else drawLegacy(c, src, size)
    }

    /** Glass in light mode: background layer lit per its luminance, foreground gently zoomed on Square with subtle fade. */
    private fun iosLayers(c: Canvas, layers: Bitmap, d: AdaptiveIconDrawable, size: Int): Float {
        val s = size.toFloat()
        val bounds = adaptiveLayerBounds(size, squareZoom(d.foreground))
        c.drawColor(Color.BLACK)
        d.background?.let { it.bounds = bounds; it.draw(c) }
        val plateLum = plateLuminance(layers)
        c.drawPaint(iosLight(s, plateLum))
        val fg = d.foreground ?: return plateLum
        val glyph = blank(size)
        fg.bounds = bounds
        fg.draw(Canvas(glyph))
        glassFade(glyph, IOS_FADE, whiteOnly = true)
        softShadow(c, glyph, size, if (plateLum > 0.8f) 0.10f else 0.14f)
        c.drawBitmap(glyph, 0f, 0f, bitmapPaint)
        glyph.recycle()
        return plateLum
    }

    /** iOS Dark's symbol: lit about 18 % at its top, about 42 % darker at its foot, over a crisp dark shadow. Recycles [glyph]. */
    private fun iosDarkGlyph(c: Canvas, glyph: Bitmap, size: Int) {
        val box = opaqueBounds(glyph)
        if (!box.isEmpty) Canvas(glyph).drawPaint(Paint().apply {
            shader = android.graphics.LinearGradient(0f, box.top.toFloat(), 0f, box.bottom.toFloat(),
                intArrayOf(0x2EFFFFFF, 0x00FFFFFF, 0x6B000000), floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        })
        val offset = IntArray(2)
        val drop = glyph.extractAlpha(Paint().apply { maskFilter = blur(size * 0.007f) }, offset)
        c.drawBitmap(drop, offset[0].toFloat(), offset[1] + size * 0.014f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.BLACK; alpha = 191
        })
        drop.recycle()
        c.drawBitmap(glyph, 0f, 0f, bitmapPaint)
        glyph.recycle()
    }

    /** A faint soft shadow of [glyph] just under it, [alpha] black. */
    /** Clear Colour's fine edge ([CLEAR_EDGE]): the symbol's shape, softly blurred, in black, centred under it. */
    private fun symbolEdge(c: Canvas, glyph: Bitmap, size: Int) {
        val offset = IntArray(2)
        val edge = glyph.extractAlpha(Paint().apply { maskFilter = blur(size * CLEAR_EDGE_SIGMA) }, offset)
        c.drawBitmap(edge, offset[0].toFloat(), offset[1].toFloat(), Paint(Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.BLACK; alpha = (255 * CLEAR_EDGE).roundToInt()
        })
        edge.recycle()
    }

    private fun softShadow(c: Canvas, glyph: Bitmap, size: Int, alpha: Float) {
        val offset = IntArray(2)
        val drop = glyph.extractAlpha(Paint().apply { maskFilter = blur(size * 0.009f) }, offset)
        c.drawBitmap(drop, offset[0].toFloat(), offset[1] + size * 0.007f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.BLACK; this.alpha = (255 * alpha).roundToInt()
        })
        drop.recycle()
    }

    /**
     * iOS's glass symbols: opaque at the top, [foot] opaque at the foot, so the plate (or the glass) shows through
     * toward the bottom. [whiteOnly]: only white and near-white parts fade (a colourful logo keeps its colours solid).
     */
    private fun glassFade(glyph: Bitmap, foot: Float, whiteOnly: Boolean) {
        val w = glyph.width
        val h = glyph.height
        val box = opaqueBounds(glyph)
        if (box.height() < 2) return
        val px = IntArray(w * h)
        glyph.getPixels(px, 0, w, 0, 0, w, h)
        val hsl = FloatArray(3)
        for (y in box.top until box.bottom) {
            val t = (y - box.top).toFloat() / (box.height() - 1)
            for (x in 0 until w) {
                val i = y * w + x
                val p = px[i]
                val a = p ushr 24
                if (a == 0) continue
                var k = t
                if (whiteOnly) {
                    androidx.core.graphics.ColorUtils.colorToHSL(p, hsl)
                    k *= (1f - chroma(p) / 0.2f).coerceIn(0f, 1f) * smooth(0.62f, 0.9f, hsl[2])
                }
                if (k <= 0f) continue
                px[i] = (p and 0x00FFFFFF) or ((a * (1f - (1f - foot) * k)).roundToInt().coerceIn(0, 255) shl 24)
            }
        }
        glyph.setPixels(px, 0, w, 0, 0, w, h)
    }

    /**
     * iOS 26's Liquid Glass rim: a crisp hairline specular reflection brightest at top-left and with a softer
     * bounce at bottom-right, easing to quiet along top-right and bottom-left. On near-white plates where white
     * glints vanish, a delicate hairline edge keeps the silhouette crisp without darkening the plate. Drawn on
     * the shape's own edge; [clip] cuts away its outer half. Off with Icons › Icon contour.
     */
    private fun iosRim(c: Canvas, size: Int, night: Boolean, plateLum: Float) {
        if (!iconShine) return
        val s = size.toFloat()
        fun argb(rgb: Int, x: Float) = ((x.coerceIn(0f, 1f) * 255).roundToInt() shl 24) or (rgb and 0x00FFFFFF)
        val path = maskPath(s)
        val rim = if (night) IOS_RIM_DARK else IOS_RIM_LIGHT
        val whiteFactor = if (night) 0f else smooth(0.72f, 0.94f, plateLum)
        if (whiteFactor > 0f) {
            val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = s * IOS_RIM_WIDTH * 0.85f
                shader = android.graphics.LinearGradient(
                    0f, 0f, s, s,
                    intArrayOf(
                        argb(0x000000, 0.04f * whiteFactor),
                        argb(0x000000, 0.11f * whiteFactor),
                        argb(0x000000, 0.05f * whiteFactor),
                    ),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            c.drawPath(path, edge)
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            shader = android.graphics.LinearGradient(
                0f, 0f, s, s,
                intArrayOf(
                    argb(0xFFFFFF, rim[0]),
                    argb(0xFFFFFF, rim[1]),
                    argb(0xFFFFFF, rim[2]),
                    argb(0xFFFFFF, rim[1] * 0.85f),
                    argb(0xFFFFFF, rim[3]),
                ),
                floatArrayOf(0f, 0.24f, 0.50f, 0.76f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        p.strokeWidth = s * IOS_RIM_WIDTH
        c.drawPath(path, p)
        p.strokeWidth = s * IOS_RIM_WIDTH * 0.5f
        c.drawPath(path, p)
    }

    /**
     * Chrome as One UI shows it: the logo at [CHROME_LOGO_FRACTION] of a pure white plate with a thin grey ring
     * around it (kept white in dark mode, no night dim), or on the dark plate for Dark icons. Under [IconShape.SQUARE]
     * the logo steps up to [CHROME_LOGO_SQUARE_FRACTION] without One UI's grey ring to match iOS. Drawn here, not from
     * Chrome's icon: versions put the logo in different layers at different sizes (one overflows the mask), so
     * shrinking the real icon came out blank or as a square crop.
     * Under the Circle shape the logo is the whole icon, as the Pixel Launcher shows it: no plate, no ring (a hair
     * past the circle's 49 % radius, so the clip's edge is all logo).
     */
    private fun createChrome(size: Int, dark: Boolean): Bitmap {
        val layers = blank(size)
        val c = Canvas(layers)
        val full = !dark && IconShape.current == IconShape.CIRCLE
        if (dark) c.drawPaint(Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, 0f, size.toFloat(), DARK_TOP, DARK_BOTTOM, Shader.TileMode.CLAMP)
        }) else c.drawColor(Color.WHITE)
        val mid = size / 2f
        val r = if (full) size * 0.495f else size * chromeLogoFraction() / 2f
        drawChromeLogo(c, mid, mid, r)
        if (!dark && !full && IconShape.current != IconShape.SQUARE) {
            val w = size * 0.014f
            c.drawCircle(mid, mid, r + w / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = w; color = 0x2E000000
            })
        }
        applyEmboss(c, size)
        return clip(layers, size)
    }

    /**
     * The Chrome logo, radius [r]: a blue centre in a white ring, and three segments (red top, yellow right, green
     * bottom left), each bounded by a line tangent to the ring, the line of the next one rotated 120°.
     */
    private fun drawChromeLogo(c: Canvas, cx: Float, cy: Float, r: Float) {
        val ring = r * CHROME_RING
        val blue = r * 0.37f
        // the red segment's lines end on the outer circle at alpha (right) and alpha + 240° (upper left)
        val alpha = Math.toDegrees(-kotlin.math.asin((ring / r).toDouble())).toFloat()
        val outer = RectF(cx - r, cy - r, cx + r, cy + r)
        val inner = RectF(cx - ring, cy - ring, cx + ring, cy + ring)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawCircle(cx, cy, r, p.apply { color = Color.WHITE })
        for ((i, col) in intArrayOf(0xFFEA4335.toInt(), 0xFFFBBC04.toInt(), 0xFF34A853.toInt()).withIndex()) {
            val rot = 120f * i
            val path = Path()
            path.arcTo(outer, alpha + 240f + rot, 120f, true)               // outer edge, clockwise to the line's end
            path.arcTo(inner, -90f + rot, -120f)                            // along the ring (lineTo its tangent point first)
            path.close()                                                    // the previous segment's line, back out
            c.drawPath(path, p.apply { color = col })
        }
        c.drawCircle(cx, cy, ring, p.apply { color = Color.WHITE })
        c.drawCircle(cx, cy, blue, p.apply { color = 0xFF4285F4.toInt() })
    }

    /**
     * Instagram's open-center camera outline ([w] × [w] centred at [cx],[cy]):
     * - When [orchidGradient] is true (Clear Colour / Minimal Colour / Puffy): Sleek Fine-Line Orchid
     *   (Round 2 mockup #3) — trimmer stroke in luminous lavender → hot orchid-pink → soft rose-pink
     *   (#D4A6FF → #FF5EB8 → #FFBCE6) with a gleaming pale-pink viewfinder dot (#FFD6F0) so it stays
     *   vivid and crisp over warm or dark frosted glass without a filled backing box.
     * - Otherwise (Fluid, Quiet Current): uniform 80 % frosted white ([CLEAR_FROST_WHITE], #CCFFFFFF).
     */
    private fun drawInstagramGlyph(c: Canvas, cx: Float, cy: Float, w: Float, orchidGradient: Boolean = false) {
        val stroke = w * if (orchidGradient) 0.087f else 0.094f
        val half = (w - stroke) / 2f
        val frameRect = RectF(cx - half, cy - half, cx + half, cy + half)
        val frameRx = w * if (orchidGradient) 0.232f else 0.225f
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            if (orchidGradient) {
                val span = w * 0.60f
                shader = android.graphics.LinearGradient(
                    cx - span, cy - span, cx + span, cy + span,
                    intArrayOf(0xFFD4A6FF.toInt(), 0xFFFF5EB8.toInt(), 0xFFFFBCE6.toInt()),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP,
                )
            } else {
                color = CLEAR_FROST_WHITE
            }
        }
        c.drawRoundRect(frameRect, frameRx, frameRx, strokePaint)
        c.drawCircle(cx, cy, w * if (orchidGradient) 0.219f else 0.212f, strokePaint)
        val dotOffset = w * if (orchidGradient) 0.272f else 0.267f
        val dotRadius = w * if (orchidGradient) 0.061f else 0.062f
        c.drawCircle(cx + dotOffset, cy - dotOffset, dotRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (orchidGradient) 0xFFFFD6F0.toInt() else CLEAR_FROST_WHITE
        })
    }

    /**
     * Pixel Camera's Graphite Body glyph for Clear Colour (option 1 of mockups/camera-frosted-colour-3.html): satin
     * dark graphite camera silhouette (#464B56 → #24272E) with subtle top bevel, silver flash dot, crisp white lens
     * ring, and Google Blue optical lens with upper-left catchlight. Coordinates are in 100ths of [s].
     */
    private fun drawCameraGlyph(c: Canvas, s: Float) {
        val k = s / 100f
        val cx = 50f * k
        val cy = 52f * k

        // G1-continuous camera silhouette (rounded body + smoothly filleted viewfinder hump)
        val body = Path().apply {
            moveTo(40.5f * k, 17.5f * k)
            lineTo(59.5f * k, 17.5f * k)
            quadTo(62.5f * k, 17.5f * k, 64.1f * k, 20.3f * k)
            lineTo(66.4f * k, 24.4f * k)
            quadTo(67.6f * k, 26.5f * k, 70.2f * k, 26.5f * k)
            lineTo(74.0f * k, 26.5f * k)
            arcTo(RectF(63.5f * k, 26.5f * k, 84.5f * k, 47.5f * k), -90f, 90f)
            arcTo(RectF(63.5f * k, 56.5f * k, 84.5f * k, 77.5f * k), 0f, 90f)
            arcTo(RectF(15.5f * k, 56.5f * k, 36.5f * k, 77.5f * k), 90f, 90f)
            arcTo(RectF(15.5f * k, 26.5f * k, 36.5f * k, 47.5f * k), 180f, 90f)
            lineTo(29.8f * k, 26.5f * k)
            quadTo(32.4f * k, 26.5f * k, 33.6f * k, 24.4f * k)
            lineTo(35.9f * k, 20.3f * k)
            quadTo(37.5f * k, 17.5f * k, 40.5f * k, 17.5f * k)
            close()
        }

        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // Satin dark graphite fill
        p.shader = android.graphics.LinearGradient(
            0f, 17.5f * k, 0f, 77.5f * k,
            0xFF464B56.toInt(), 0xFF24272E.toInt(), Shader.TileMode.CLAMP
        )
        c.drawPath(body, p)

        // Subtle sculpted top inner bevel along upward-facing contours
        if (iconShine) {
            c.save()
            c.clipPath(body)
            c.drawPath(body, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.2f * k
                shader = android.graphics.LinearGradient(
                    0f, 17.5f * k, 0f, 44f * k,
                    0x48FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP
                )
            })
            c.restore()
        }

        // Subtle anodized-silver flash indicator dot
        p.shader = null
        p.color = 0xA5C3CAD4.toInt()
        c.drawCircle(73.2f * k, 35.8f * k, 2.3f * k, p)

        // Soft recessed shadow under the white lens ring
        c.drawCircle(cx, cy + 0.9f * k, 18.4f * k, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x58000000
            maskFilter = blur(1.4f * k)
        })

        // Crisp white lens ring
        p.shader = android.graphics.LinearGradient(
            0f, 33f * k, 0f, 71f * k,
            0xFFFFFFFF.toInt(), 0xFFECF0F6.toInt(), Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, 18.2f * k, p)

        // Subtle deep-blue inner rim framing the lens
        p.shader = null
        p.color = 0xFF163E94.toInt()
        c.drawCircle(cx, cy, 13.7f * k, p)

        // Vivid Google Blue optical lens
        p.shader = android.graphics.LinearGradient(
            0f, 38f * k, 0f, 66f * k,
            0xFF5898FC.toInt(), 0xFF2668E0.toInt(), Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, 13.2f * k, p)

        // Delicate upper-left optical glass catchlight
        c.save()
        c.clipPath(Path().apply { addCircle(cx, cy, 13.2f * k, Path.Direction.CW) })
        p.shader = android.graphics.RadialGradient(
            cx - 3.6f * k, cy - 3.8f * k, 6.8f * k,
            intArrayOf(0x58FFFFFF, 0x18FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, 13.2f * k, p)
        c.restore()
    }

    /**
     * Clear foreground pixels that match the opaque background under them (they read as background in the icon),
     * then what's left stranded around the cleared area: the edge and drop shadow of a tile drawn into the
     * foreground, which would otherwise outline it on the dark plate. Detail away from cleared areas is untouched.
     */
    private fun keyOutBackground(fg: IntArray, bg: IntArray, size: Int) {
        val n = size * size
        val src = fg.copyOf()
        val cleared = IntArray(n)
        for (i in 0 until n) {
            val a = Color.alpha(fg[i])
            if (a == 0 || Color.alpha(bg[i]) < 128) continue
            val k = smooth(0.06f, 0.16f, colorDistance(fg[i], bg[i]))
            if (k >= 1f) continue
            fg[i] = (fg[i] and 0x00FFFFFF) or ((a * k).roundToInt() shl 24)
            if (a > 128 && k < 0.5f) cleared[i] = 1
        }
        val edge = unblendEdges(fg, src, bg, size)
        val clearedSum = summedArea(cleared, size)
        if (clearedSum[n + 2 * size] == 0) return
        val solidSum = summedArea(IntArray(n) { if (Color.alpha(fg[it]) > 128) 1 else 0 }, size)
        val r = max(2, size / 48)
        for (y in 0 until size) for (x in 0 until size) {
            val i = y * size + x
            if (Color.alpha(fg[i]) == 0) continue
            val x0 = max(0, x - r); val y0 = max(0, y - r)
            val x1 = minOf(size, x + r + 1); val y1 = minOf(size, y + r + 1)
            val area = ((x1 - x0) * (y1 - y0)).toFloat()
            if (boxSum(clearedSum, size, x0, y0, x1, y1) / area >= 0.15f &&
                boxSum(solidSum, size, x0, y0, x1, y1) / area < 0.3f) { fg[i] = 0; cleared[i] = 1 }
        }
        // a shadow's faint outer reach: translucent pixels joined to the cleared area go with it
        val queue = ArrayDeque<Int>()
        for (i in 0 until n) if (cleared[i] == 1) queue.add(i)
        val nb = IntArray(4)
        while (queue.isNotEmpty()) {
            val i = queue.removeFirst()
            val x = i % size
            neighbours(nb, i, x, size)
            for (j in nb) {
                if (j < 0 || j >= n || cleared[j] == 1 || edge[j]) continue
                val a = Color.alpha(fg[j])
                if (a == 0 || a > 128) continue
                fg[j] = 0; cleared[j] = 1; queue.add(j)
            }
        }
    }

    /**
     * Edge pixels drawn against the background are part logo colour, part background: a logo on a white square inside
     * the foreground layer (Skipii), a legacy icon on its tray, or a white logo whose see-through edge is mixed with
     * the brand colour drawn under it (Life360). Kept as they are, they ring the logo in a pale, dotted fringe on the
     * dark plate. Each pixel beside the background is judged as it shows over the background, and takes the colour of
     * the strongest solid logo pixel next to it instead, with the share of that colour it holds as its alpha. [src]:
     * the pixels as drawn, [fg]: the foreground being built. Returns the pixels it changed.
     */
    private fun unblendEdges(fg: IntArray, src: IntArray, bg: IntArray, size: Int): BooleanArray {
        val n = size * size
        // each pixel as it shows: over the background where that's solid
        val shown = IntArray(n) {
            val s = src[it]; val b = bg[it]
            if (Color.alpha(b) >= 128) androidx.core.graphics.ColorUtils.compositeColors(s, b or (0xFF shl 24)) else s
        }
        val d = FloatArray(n) {
            if (Color.alpha(bg[it]) >= 128 || Color.alpha(src[it]) > 128) colorDistance(shown[it], bg[it]) else -1f
        }
        val done = BooleanArray(n)
        val r = max(1, size / 96)
        for (y in 0 until size) for (x in 0 until size) {
            val i = y * size + x
            if (d[i] < 0f || Color.alpha(src[i]) == 0) continue
            var nearBg = false
            var best = -1
            var bestD = d[i] + 0.05f
            for (yy in max(0, y - r)..minOf(size - 1, y + r)) for (xx in max(0, x - r)..minOf(size - 1, x + r)) {
                val j = yy * size + xx
                if (d[j] < 0f) continue
                if (d[j] < 0.06f) nearBg = true
                // only solid logo pixels give the colour (not a translucent shadow)
                if (d[j] > bestD && Color.alpha(src[j]) > 128) { bestD = d[j]; best = j }
            }
            if (!nearBg || best < 0) continue
            // p = b + t (f - b): how far along from the background to the logo colour; a pixel well off that line
            // is detail of its own, not a blend
            val p = shown[i]; val b = bg[i]; val f = shown[best]
            val fr = (Color.red(f) - Color.red(b)).toFloat()
            val fgr = (Color.green(f) - Color.green(b)).toFloat()
            val fb = (Color.blue(f) - Color.blue(b)).toFloat()
            val pr = (Color.red(p) - Color.red(b)).toFloat()
            val pg = (Color.green(p) - Color.green(b)).toFloat()
            val pb = (Color.blue(p) - Color.blue(b)).toFloat()
            // the logo pixel can be this pixel's background colour exactly (a background layer that varies): no line
            val len2 = fr * fr + fgr * fgr + fb * fb
            if (len2 < 1f) continue
            val t = ((pr * fr + pg * fgr + pb * fb) / len2).coerceIn(0f, 1f)
            val er = pr - t * fr; val eg = pg - t * fgr; val eb = pb - t * fb
            if (kotlin.math.sqrt(er * er + eg * eg + eb * eb) / 441.7f > 0.08f) continue
            fg[i] = (f and 0x00FFFFFF) or ((255 * t).roundToInt() shl 24)
            done[i] = true
        }
        return done
    }

    /** Summed-area table of [v] ([size]² values), (size + 1)² entries with a zero first row and column. */
    private fun summedArea(v: IntArray, size: Int): IntArray {
        val w = size + 1
        val s = IntArray(w * w)
        for (y in 0 until size) {
            var row = 0
            for (x in 0 until size) {
                row += v[y * size + x]
                s[(y + 1) * w + x + 1] = s[y * w + x + 1] + row
            }
        }
        return s
    }

    private fun boxSum(s: IntArray, size: Int, x0: Int, y0: Int, x1: Int, y1: Int): Int {
        val w = size + 1
        return s[y1 * w + x1] - s[y0 * w + x1] - s[y1 * w + x0] + s[y0 * w + x0]
    }

    /** The brand colour as a glyph on the dark plate: kept vivid and lifted to read (white if it has no hue). */
    private fun glyphTint(brand: Int): Int {
        val hsl = FloatArray(3)
        androidx.core.graphics.ColorUtils.colorToHSL(brand, hsl)
        if (chroma(brand) < 0.08f) return 0xFFF2F2F4.toInt()
        hsl[1] = hsl[1].coerceIn(0.45f, 0.9f)
        hsl[2] = hsl[2].coerceIn(0.58f, 0.72f)
        return androidx.core.graphics.ColorUtils.HSLToColor(hsl)
    }

    /** Average colour of the opaque pixels, or null if there are none. */
    private fun averageColor(px: IntArray): Int? {
        var r = 0L; var g = 0L; var b = 0L; var k = 0L
        for (p in px) if (Color.alpha(p) > 128) { r += Color.red(p); g += Color.green(p); b += Color.blue(p); k++ }
        return if (k == 0L) null else Color.rgb((r / k).toInt(), (g / k).toInt(), (b / k).toInt())
    }

    /** Share of the mask (its inscribed circle, near enough) that [px] covers. */
    private fun coverage(px: IntArray, size: Int): Float {
        val h = size / 2f
        val r2 = (size * 0.48f) * (size * 0.48f)
        var inside = 0; var covered = 0f
        for (y in 0 until size) for (x in 0 until size) {
            val dx = x - h; val dy = y - h
            if (dx * dx + dy * dy > r2) continue
            inside++
            covered += Color.alpha(px[y * size + x]) / 255f
        }
        return if (inside == 0) 0f else covered / inside
    }

    /** How coloured [c] is, 0 (grey, white or black) to 1, whatever its lightness. */
    private fun chroma(c: Int): Float {
        val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
        return (maxOf(r, g, b) - minOf(r, g, b)) / 255f
    }

    private fun colorDistance(a: Int, b: Int): Float {
        val dr = Color.red(a) - Color.red(b); val dg = Color.green(a) - Color.green(b); val db = Color.blue(a) - Color.blue(b)
        return kotlin.math.sqrt((dr * dr + dg * dg + db * db).toFloat()) / 441.7f
    }

    private fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun tone(plate: Int, glyph: Int, away: Int, up: Float, dn: Float): Int =
        (plate + (glyph - plate) * up + (away - plate) * dn).roundToInt().coerceIn(0, 255)

    private fun luminance(c: Int) = (Color.red(c) * 0.2126f + Color.green(c) * 0.7152f + Color.blue(c) * 0.0722f) / 255f

    /** Median colour of the ring just inside the mask edge (the icon's own background colour). */
    private fun ringMedian(px: IntArray, size: Int): Int {
        val r = ArrayList<Int>(); val g = ArrayList<Int>(); val b = ArrayList<Int>()
        val h = size / 2f
        for (y in 0 until size) for (x in 0 until size) {
            val d = kotlin.math.hypot(x - h, y - h)
            if (d > size * 0.36f && d < size * 0.44f) {
                val p = px[y * size + x]; r += Color.red(p); g += Color.green(p); b += Color.blue(p)
            }
        }
        if (r.isEmpty()) return TRAY_COLOR
        r.sort(); g.sort(); b.sort()
        return Color.rgb(r[r.size / 2], g[g.size / 2], b[b.size / 2])
    }

    /**
     * Render [src] as a One UI 8.5 icon of [size] px. [opaqueBase] false keeps a see-through background layer
     * see-through (glass icons) instead of over black.
     */
    fun create(src: Drawable, size: Int, night: Boolean = isNight(), opaqueBase: Boolean = true): Bitmap {
        val layers = blank(size)
        val c = Canvas(layers)
        if (src is AdaptiveIconDrawable) {
            drawAdaptive(c, src, size, opaqueBase)
        } else {
            drawLegacy(c, src, size)
        }
        applyEmboss(c, size)
        if (night) c.drawPaint(nightPaint)
        return clip(layers, size)
    }

    private fun chromeLogoFraction(): Float =
        if (IconShape.current == IconShape.SQUARE) CHROME_LOGO_SQUARE_FRACTION else CHROME_LOGO_FRACTION

    /**
     * Optical zoom for an adaptive foreground under [IconShape.SQUARE] (`1f` for every other shape). Probes [fg]
     * at [SQUARE_PROBE_SIZE] px without mutating its bounds permanently.
     */
    private fun squareZoom(fg: Drawable?): Float {
        if (fg == null || IconShape.current != IconShape.SQUARE) return 1f
        val s = SQUARE_PROBE_SIZE
        val probe = blank(s)
        val saved = fg.copyBounds()
        fg.bounds = adaptiveLayerBounds(s, 1f)
        fg.draw(Canvas(probe))
        fg.bounds = saved
        val px = IntArray(s * s)
        probe.getPixels(px, 0, s, 0, 0, s, s)
        probe.recycle()
        return squareZoomFromPixels(px, s)
    }

    /** Average relative luminance (`0..1`) of a rendered plate bitmap, sampled on an 8×8 interior grid. */
    private fun plateLuminance(b: Bitmap): Float {
        val w = b.width
        val h = b.height
        if (w <= 0 || h <= 0) return 0.5f
        var sum = 0f
        var n = 0
        for (gy in 1..8) {
            val y = (h * gy / 9).coerceIn(0, h - 1)
            for (gx in 1..8) {
                val x = (w * gx / 9).coerceIn(0, w - 1)
                val p = b.getPixel(x, y)
                if (Color.alpha(p) < 128) continue
                sum += luminance(p)
                n++
            }
        }
        return if (n > 0) sum / n else 0.5f
    }

    private fun drawAdaptive(
        c: Canvas,
        d: AdaptiveIconDrawable,
        size: Int,
        opaqueBase: Boolean = true,
        allowSquareZoom: Boolean = true,
        zoomOverride: Float? = null,
    ) {
        if (opaqueBase) c.drawColor(Color.BLACK)
        // AdaptiveIconDrawable layers are 1.5x the masked bounds (viewport 72/108, EXTRA_INSET 25 %),
        // gently zoomed around the centre under IconShape.SQUARE when the foreground has safe margin.
        val zoom = zoomOverride ?: if (allowSquareZoom) squareZoom(d.foreground) else 1f
        val b = adaptiveLayerBounds(size, zoom)
        d.background?.let { it.bounds = b; it.draw(c) }
        d.foreground?.let { it.bounds = b; it.draw(c) }
    }

    /**
     * SemAppIconSolution.getAppIconAlphaRelativeScaleForIconTray(): sample 8 points on a 192 grid; if all
     * are opaque (alpha > 26) and the icon is square → crop (full bleed); otherwise contain at 0.72 on a
     * #FEFEFE tray (0.78 under Square so legacy icons match zoomed adaptive ones).
     */
    private fun drawLegacy(c: Canvas, d: Drawable, size: Int) {
        val iw = d.intrinsicWidth.takeIf { it > 0 } ?: size
        val ih = d.intrinsicHeight.takeIf { it > 0 } ?: size
        val probe = blank(ANALYSIS_SIZE)
        val scale = ANALYSIS_SIZE.toFloat() / max(iw, ih)
        val pw = (iw * scale).roundToInt()
        val ph = (ih * scale).roundToInt()
        val pl = (ANALYSIS_SIZE - pw) / 2
        val pt = (ANALYSIS_SIZE - ph) / 2
        d.setBounds(pl, pt, pl + pw, pt + ph)
        d.draw(Canvas(probe))

        // transparent margin (IconScale.alpha): trim to content bounds
        val content = opaqueBounds(probe)
        var filled = 0
        if (!content.isEmpty) {
            for (p in ONE_DOT) {
                val x = content.left + p[0] * content.width() / ANALYSIS_SIZE
                val y = content.top + p[1] * content.height() / ANALYSIS_SIZE
                if (Color.alpha(probe.getPixel(x.coerceIn(0, ANALYSIS_SIZE - 1), y.coerceIn(0, ANALYSIS_SIZE - 1))) > 26) filled++
            }
        }
        val square = kotlin.math.abs(content.width() - content.height()) <= 2
        val target = RectF()
        if (filled == 8 && square) {
            // CROP: content fills the whole icon
            target.set(0f, 0f, size.toFloat(), size.toFloat())
        } else {
            c.drawColor(TRAY_COLOR)
            val squareShape = IconShape.current == IconShape.SQUARE
            val s = if (filled == 8) (if (squareShape) 0.74f else 0.68f) else (if (squareShape) CONTAIN_SCALE_SQUARE else CONTAIN_SCALE)
            val cw = content.width().coerceAtLeast(1)
            val ch = content.height().coerceAtLeast(1)
            val fit = size * s / max(cw, ch)
            val w = cw * fit
            val h = ch * fit
            target.set((size - w) / 2f, (size - h) / 2f, (size + w) / 2f, (size + h) / 2f)
        }
        c.drawBitmap(probe, content, target, bitmapPaint)
        probe.recycle()
    }

    private fun opaqueBounds(b: Bitmap): Rect {
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        var l = w; var t = h; var r = -1; var bt = -1
        for (y in 0 until h) for (x in 0 until w) {
            if ((px[y * w + x] ushr 24) > 26) {
                if (x < l) l = x
                if (x > r) r = x
                if (y < t) t = y
                if (y > bt) bt = y
            }
        }
        return if (r < 0) Rect() else Rect(l, t, r + 1, bt + 1)
    }

    /**
     * A see-through theme's folder preview (the symbol alone, AppInfo.previewIcon) with the icons' contour along its
     * edge and no plate, so each app keeps a faint outline on the folder's glass (user, 0.250, after 0.238 took the
     * whole edge away). Off with Icon contour, as on Home. A new bitmap; [symbol] is left as it is.
     */
    fun withContour(symbol: Bitmap): Bitmap {
        if (!iconShine) return symbol
        val out = symbol.copy(Bitmap.Config.ARGB_8888, true) ?: return symbol
        val size = out.width
        val c = Canvas(out)
        c.save()
        c.clipPath(maskPath(size.toFloat()))     // the rims (and the stroked ones of other shapes) stay inside the shape
        applyEmboss(c, size)
        c.restore()
        return out
    }

    private fun applyEmboss(c: Canvas, size: Int) {
        if (!iconShine) return
        // the bitmaps follow the squircle's edge; another shape gets the same rims drawn along its own
        if (!IconShape.isSquircle) { IconShape.drawEmboss(c, size); return }
        val dst = Rect(0, 0, size, size)
        c.drawBitmap(highlight, null, dst, highlightPaint)
        c.drawBitmap(shadow, null, dst, shadowPaint)
    }

    /**
     * A new [size]² bitmap, cleared to transparent. Only some icons, only on the user's Android 17 phone and only
     * in Dot, came out with opaque white corners; [clip] leaves everything outside the shape untouched, so a new
     * bitmap that isn't cleared would keep a freed icon's pixels there. Not reproduced, so this is a guard, not a
     * confirmed fix.
     */
    private fun blank(size: Int): Bitmap =
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.TRANSPARENT) }

    private fun clip(layers: Bitmap, size: Int): Bitmap {
        val out = blank(size)
        val path = maskPath(size.toFloat())
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.shader = BitmapShader(layers, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        Canvas(out).drawPath(path, p)
        layers.recycle()
        return out
    }
}
