/**
 * m3kit.js — Material Design 3 design system para la plataforma de creador
 * headless. Genera el mismo CSS de tokens que Material Theme Builder produce
 * a partir de un seed (roles de color claro/oscuro, paleta de referencia,
 * escala tipográfica, shape, elevation, state layers) y provee componentes
 * M3 listos para video: todo consumido vía var(--md-sys-color-*), cero hex
 * en el código de los componentes.
 *
 * Script CLASICO (sin módulos ES): los demos/studio abren por file:// y los
 * ES modules fallan por CORS. Funciona en browser (window.M3Kit) y en Node
 * (module.exports) para los tests de aceptación.
 *
 * Dependencia: m3/vendor/mcu.iife.js (material-color-utilities 0.3.0, Apache-2.0)
 * debe cargarse ANTES. La matemática de color es idéntica a la del color-pack
 * del proyecto (scripts/colorpack/generate_pack.mjs), así que los valores de
 * roles son byte a byte los mismos para el mismo seed/variante/contraste.
 *
 * API:
 *   M3Kit.tokens.roles({seed, variant, contrast})   -> { light: {kebab: '#hex'}, dark: {...} }
 *   M3Kit.tokens.css({...opts, typeface})           -> stylesheet completo (string)
 *   M3Kit.tokens.apply({...opts})                   -> inyecta <style data-m3-tokens> (browser)
 *   M3Kit.ui.injectStyles()                         -> inyecta CSS de componentes (idempotente)
 *   M3Kit.ui.chip() | button() | card() | progress() | ring() | switchEl() ...
 *   M3Kit.motion                                    -> easings M3 + springs (usa CueLib.Ease si está)
 *
 * Escalado en video: el CSS de componentes está en em con base 16px. Una card
 * de cuelib setea fontSize en cqw en el wrapper y TODO el componente escala
 * proporcional (los px del spec M3 se vuelven proporcionales al frame).
 */
(function (root, factory) {
  var M3 = factory(root, root.MCU);
  root.M3Kit = M3;
  if (typeof module !== 'undefined' && module.exports) module.exports = M3;
})(typeof window !== 'undefined' ? window : globalThis, function (root, MCU) {
  'use strict';

  if (!MCU) {
    throw new Error('[M3Kit] falta m3/vendor/mcu.iife.js: cargalo ANTES de m3kit.js');
  }

  var VERSION = '0.1.0';

  /* ============================================================ *
   * 1) CONSTANTES DEL SISTEMA
   * ============================================================ */

  /** 36 roles semánticos por esquema (orden M3 estándar, igual al color-pack). */
  var ROLES = [
    'primary', 'onPrimary', 'primaryContainer', 'onPrimaryContainer',
    'secondary', 'onSecondary', 'secondaryContainer', 'onSecondaryContainer',
    'tertiary', 'onTertiary', 'tertiaryContainer', 'onTertiaryContainer',
    'error', 'onError', 'errorContainer', 'onErrorContainer',
    'background', 'onBackground', 'surface', 'onSurface',
    'surfaceVariant', 'onSurfaceVariant', 'outline', 'outlineVariant',
    'shadow', 'scrim', 'inverseSurface', 'inverseOnSurface', 'inversePrimary',
    'surfaceDim', 'surfaceBright',
    'surfaceContainerLowest', 'surfaceContainerLow', 'surfaceContainer',
    'surfaceContainerHigh', 'surfaceContainerHighest'
  ];

  /** Paletas de referencia -> propiedades del esquema. */
  var PALETTES = [
    ['primary', 'primaryPalette'],
    ['secondary', 'secondaryPalette'],
    ['tertiary', 'tertiaryPalette'],
    ['error', 'errorPalette'],
    ['neutral', 'neutralPalette'],
    ['neutral-variant', 'neutralVariantPalette']
  ];
  var TONES = [0, 10, 20, 30, 40, 50, 60, 70, 80, 90, 95, 99, 100];

  /** Variantes de esquema M3 (clases de mcu 0.3.0). */
  var VARIANTS = {
    'tonal-spot': 'SchemeTonalSpot',
    'vibrant': 'SchemeVibrant',
    'expressive': 'SchemeExpressive',
    'fidelity': 'SchemeFidelity',
    'content': 'SchemeContent',
    'neutral': 'SchemeNeutral',
    'rainbow': 'SchemeRainbow',
    'fruit-salad': 'SchemeFruitSalad',
    'monochrome': 'SchemeMonochrome'
  };

  /** Escala tipográfica M3: [familia, weight, size, line-height, tracking] en px. */
  var TYPE_SCALE = {
    'display-large':  ['brand', 400, 57, 64, -0.25],
    'display-medium': ['brand', 400, 45, 52, 0],
    'display-small':  ['brand', 400, 36, 44, 0],
    'headline-large': ['brand', 400, 32, 40, 0],
    'headline-medium': ['brand', 400, 28, 36, 0],
    'headline-small': ['brand', 400, 24, 32, 0],
    'title-large':    ['plain', 400, 22, 28, 0],
    'title-medium':   ['plain', 500, 16, 24, 0.15],
    'title-small':    ['plain', 500, 14, 20, 0.1],
    'body-large':     ['plain', 400, 16, 24, 0.5],
    'body-medium':    ['plain', 400, 14, 20, 0.25],
    'body-small':     ['plain', 400, 12, 16, 0.4],
    'label-large':    ['plain', 500, 14, 20, 0.1],
    'label-medium':   ['plain', 500, 12, 16, 0.5],
    'label-small':    ['plain', 500, 11, 16, 0.5]
  };

  /** Shape scale M3 (esquinas en px). */
  var SHAPE = [
    ['none', 0], ['extra-small', 4], ['small', 8], ['medium', 12],
    ['large', 16], ['extra-large', 28], ['full', 9999]
  ];

  /** Elevation M3: box-shadows oficiales (dos capas por nivel).
   *  El rgba(0,0,0,…) es el VALOR FÍSICO del shadow token según el spec M3,
   *  igual que el verde de chroma-key: constante física, no decisión de diseño. */
  var ELEVATION = {
    0: 'none',
    1: '0px 1px 2px 0px rgba(0,0,0,0.30), 0px 1px 3px 1px rgba(0,0,0,0.15)',
    2: '0px 1px 2px 0px rgba(0,0,0,0.30), 0px 2px 6px 2px rgba(0,0,0,0.15)',
    3: '0px 1px 3px 0px rgba(0,0,0,0.30), 0px 4px 8px 3px rgba(0,0,0,0.15)',
    4: '0px 2px 3px 0px rgba(0,0,0,0.30), 0px 6px 10px 4px rgba(0,0,0,0.15)',
    5: '0px 4px 4px 0px rgba(0,0,0,0.30), 0px 8px 12px 6px rgba(0,0,0,0.15)'
  };

  /** State layers M3 (opacidades del overlay con color on-*). */
  var STATE = {
    'hover': 0.08, 'focus': 0.10, 'pressed': 0.10, 'dragged': 0.16
  };

  /** Duraciones oficiales M3, en segundos (para seek(t)). */
  var DURATIONS = {
    short1: 0.05, short2: 0.10, short3: 0.15, short4: 0.20,
    medium1: 0.25, medium2: 0.30, medium3: 0.35, medium4: 0.40,
    long1: 0.45, long2: 0.50, long3: 0.55, long4: 0.60,
    extraLong1: 0.70, extraLong2: 0.80, extraLong3: 0.90, extraLong4: 1.00
  };

  /** Tipografías por defecto (la plataforma embebe Inter/Anton OFL en cuelib). */
  var DEFAULT_TYPEFACES = {
    plain: "'Inter', system-ui, -apple-system, 'Segoe UI', sans-serif",
    brand: "'Anton', 'Inter', system-ui, sans-serif"
  };

  function kebab(name) {
    return name.replace(/([a-z0-9])([A-Z])/g, '$1-$2').toLowerCase();
  }

  function clamp(v, a, b) { return Math.min(b, Math.max(a, v)); }

  /* ============================================================ *
   * 2) TOKENS DESDE SEED (paridad con Material Theme Builder)
   * ============================================================ */

  function normalize(opts) {
    opts = opts || {};
    if (!opts.seed) throw new Error('[M3Kit] tokens requiere opts.seed (hex, con o sin #)');
    var variant = opts.variant || 'tonal-spot';
    if (!VARIANTS[variant]) {
      throw new Error('[M3Kit] variante desconocida "' + variant + '". Válidas: ' + Object.keys(VARIANTS).join(', '));
    }
    return {
      seed: String(opts.seed).charAt(0) === '#' ? opts.seed : '#' + opts.seed,
      variant: variant,
      contrast: opts.contrast == null ? 0 : clamp(Number(opts.contrast) || 0, 0, 1),
      typeface: opts.typeface || null
    };
  }

  function schemeFor(n, dark) {
    var Cls = MCU[VARIANTS[n.variant]];
    return new Cls(MCU.Hct.fromInt(MCU.argbFromHex(n.seed)), dark, n.contrast);
  }

  function roleMap(scheme) {
    var map = {};
    for (var i = 0; i < ROLES.length; i++) {
      map[kebab(ROLES[i])] = MCU.hexFromArgb(scheme[ROLES[i]]);
    }
    return map;
  }

  function refPaletteMap(scheme) {
    var map = {};
    for (var i = 0; i < PALETTES.length; i++) {
      var pal = scheme[PALETTES[i][1]];
      var tones = {};
      for (var t = 0; t < TONES.length; t++) tones[String(TONES[t])] = MCU.hexFromArgb(pal.tone(TONES[t]));
      map[PALETTES[i][0]] = tones;
    }
    return map;
  }

  var tokens = {
    version: VERSION,

    /** Roles de color claro + oscuro para un seed. Determinista. */
    roles: function (opts) {
      var n = normalize(opts);
      return { light: roleMap(schemeFor(n, false)), dark: roleMap(schemeFor(n, true)) };
    },

    /** Paleta de referencia fija (tonos 0-100), independiente del esquema. */
    refPalette: function (opts) {
      return refPaletteMap(schemeFor(normalize(opts), false));
    },

    /** Bloque de tokens tipográficos (typefaces + escala completa M3). */
    typescaleCss: function (typeface) {
      var tf = { plain: DEFAULT_TYPEFACES.plain, brand: DEFAULT_TYPEFACES.brand };
      if (typeface && typeface.plain) tf.plain = typeface.plain;
      if (typeface && typeface.brand) tf.brand = typeface.brand;
      var out = [];
      out.push('  /* Typeface refs */');
      out.push('  --md-ref-typeface-plain: ' + tf.plain + ';');
      out.push('  --md-ref-typeface-brand: ' + tf.brand + ';');
      out.push('  --md-ref-typeface-weight-regular: 400;');
      out.push('  --md-ref-typeface-weight-medium: 500;');
      out.push('  --md-ref-typeface-weight-bold: 700;');
      out.push('');
      out.push('  /* Type scale (forma larga, igual a la salida de Theme Builder) */');
      var names = Object.keys(TYPE_SCALE);
      for (var i = 0; i < names.length; i++) {
        var k = kebab(names[i]);
        var s = TYPE_SCALE[names[i]];
        var fam = s[0] === 'brand' ? 'var(--md-ref-typeface-brand)' : 'var(--md-ref-typeface-plain)';
        var w = s[1] === 500 ? 'var(--md-ref-typeface-weight-medium)' : 'var(--md-ref-typeface-weight-regular)';
        out.push('  --md-sys-typescale-' + k + '-font: ' + fam + ';');
        out.push('  --md-sys-typescale-' + k + '-weight: ' + w + ';');
        out.push('  --md-sys-typescale-' + k + '-size: ' + s[2] + 'px;');
        out.push('  --md-sys-typescale-' + k + '-line-height: ' + s[3] + 'px;');
        out.push('  --md-sys-typescale-' + k + '-letter-spacing: ' + s[4] + 'px;');
        out.push('  --md-sys-typescale-' + k + ': ' + s[1] + ' ' + s[2] + 'px/' + s[3] + 'px ' + fam + ';');
      }
      return out.join('\n');
    },

    /** CSS de shape + elevation + state (constantes del sistema, no dependen del seed). */
    systemCss: function () {
      var out = [];
      out.push('  /* Shape scale */');
      for (var i = 0; i < SHAPE.length; i++) {
        out.push('  --md-sys-shape-corner-' + SHAPE[i][0] + ': ' + SHAPE[i][1] + 'px;');
      }
      out.push('');
      out.push('  /* Elevation (sombras oficiales M3) */');
      var levels = Object.keys(ELEVATION);
      for (var e = 0; e < levels.length; e++) {
        out.push('  --md-sys-elevation-level' + levels[e] + ': ' + ELEVATION[levels[e]] + ';');
      }
      out.push('');
      out.push('  /* State layers */');
      var states = Object.keys(STATE);
      for (var s = 0; s < states.length; s++) {
        out.push('  --md-sys-state-' + states[s] + '-state-layer-opacity: ' + STATE[states[s]] + ';');
      }
      return out.join('\n');
    },

    /**
     * Stylesheet completo estilo Theme Builder: roles claro/oscuro (con
     * [data-theme="dark"] y media query), paleta de referencia, tipografía,
     * shape, elevation y state. Determinista: mismo input, mismo string.
     */
    css: function (opts) {
      var n = normalize(opts);
      var light = roleMap(schemeFor(n, false));
      var dark = roleMap(schemeFor(n, true));
      var ref = refPaletteMap(schemeFor(n, false));

      var roleLines = function (map, indent) {
        return ROLES.map(function (r) { return indent + '--md-sys-color-' + kebab(r) + ': ' + map[kebab(r)] + ';'; }).join('\n');
      };
      var refLines = [];
      var pals = Object.keys(ref);
      for (var i = 0; i < pals.length; i++) {
        var tones = Object.keys(ref[pals[i]]);
        for (var t = 0; t < tones.length; t++) {
          refLines.push('  --md-ref-palette-' + pals[i] + '-' + tones[t] + ': ' + ref[pals[i]][tones[t]] + ';');
        }
      }

      var header =
        '/*\n' +
        ' * Material Design 3 tokens — generado por m3kit ' + VERSION + ' (mcu 0.3.0)\n' +
        ' * seed ' + n.seed + ' | variante ' + n.variant + ' | contraste ' + n.contrast + '\n' +
        ' * NO editar a mano: regenerar con M3Kit.tokens.apply(...) o tokens.css(...)\n' +
        ' */\n';

      return header
        + ':root {\n  color-scheme: light;\n' + roleLines(light, '  ') + '\n}\n\n'
        + '[data-theme="dark"] {\n  color-scheme: dark;\n' + roleLines(dark, '  ') + '\n}\n\n'
        + '@media (prefers-color-scheme: dark) {\n  :root:not([data-theme="light"]) {\n    color-scheme: dark;\n'
        + roleLines(dark, '    ') + '\n  }\n}\n\n'
        + ':root {\n  /* Paleta de referencia (tonos fijos, independiente del esquema) */\n'
        + refLines.join('\n') + '\n\n'
        + tokens.typescaleCss(n.typeface) + '\n\n'
        + tokens.systemCss() + '\n}\n';
    },

    /** Inyecta (o reemplaza) el <style data-m3-tokens> en <head>. Browser only. */
    apply: function (opts) {
      if (typeof document === 'undefined') {
        throw new Error('[M3Kit] tokens.apply requiere DOM (usá tokens.css() en Node)');
      }
      var css = tokens.css(opts);
      var id = 'm3-tokens';
      var el = document.getElementById(id);
      if (!el) {
        el = document.createElement('style');
        el.id = id;
        document.head.appendChild(el);
      }
      el.textContent = css;
      return css;
    }
  };

  /* ============================================================ *
   * 3) MOTION — easings M3 + springs. Si cuelib está cargado, usa
   *    CueLib.Ease (fuente canónica, con tests matemáticos); si no,
   *    incluye un fallback mínimo con la misma matemática.
   * ============================================================ */

  function fallbackMotion() {
    /* Solución de bezier cúbica por Newton-Raphson + bisección (la misma
       técnica del pathInterpolator de Android; implementación propia). */
    function cubic(x1, y1, x2, y2) {
      function A(a1, a2) { return 1.0 - 3.0 * a2 + 3.0 * a1; }
      function B(a1, a2) { return 3.0 * a2 - 6.0 * a1; }
      function C(a1) { return 3.0 * a1; }
      function calcBezier(t, a1, a2) { return ((A(a1, a2) * t + B(a1, a2)) * t + C(a1)) * t; }
      function slopeBezier(t, a1, a2) { return 3 * A(a1, a2) * t * t + 2 * B(a1, a2) * t + C(a1); }
      return function (x) {
        if (x <= 0) return 0;
        if (x >= 1) return 1;
        var t = x, i, s, d;
        for (i = 0; i < 8; i++) {
          s = calcBezier(t, x1, x2) - x;
          if (Math.abs(s) < 1e-6) return calcBezier(t, y1, y2);
          d = slopeBezier(t, x1, x2);
          if (Math.abs(d) < 1e-7) break;
          t -= s / d;
        }
        var lo = 0, hi = 1; t = x;
        for (i = 0; i < 24; i++) {
          s = calcBezier(t, x1, x2) - x;
          if (Math.abs(s) < 1e-6) break;
          if (s > 0) hi = t; else lo = t;
          t = (lo + hi) / 2;
        }
        return calcBezier(t, y1, y2);
      };
    }
    /* La "emphasized" de M3 son DOS segmentos cúbicos (pathInterpolator de Android):
       M 0,0 C .05,0 .133333,.06 .166666,.4 C .208333,.82 .25,1 1,1 */
    function emphasized(p) {
      if (p <= 0) return 0;
      if (p >= 1) return 1;
      var split = 0.166666;
      if (p < split) {
        return cubic(0.05 / split, 0, 0.133333 / split, 0.4)(p / split) * 0.4;
      }
      return 0.4 + cubic((0.208333 - split) / (1 - split), 0.82, (0.25 - split) / (1 - split), 1)((p - split) / (1 - split)) * 0.6;
    }
    /* Springs subamortiguados en forma cerrada (idéntica a engine/ease.js):
       x(t) = 1 - e^(-zeta*wn*t) (cos(wd t) + (zeta*wn/wd) sin(wd t)) */
    function springFn(zeta, f) {
      var wn = 2 * Math.PI * f;
      if (zeta >= 1) {
        return function (t) {
          if (t <= 0) return 0;
          if (t >= 1) return 1;
          var k = wn * t;
          return 1 - Math.exp(-k) * (1 + k);
        };
      }
      var wd = wn * Math.sqrt(1 - zeta * zeta);
      return function (t) {
        if (t <= 0) return 0;
        if (t >= 1) return 1;
        var k = wn * t;
        return 1 - Math.exp(-zeta * k) * (Math.cos(wd * t) + (zeta * wn / wd) * Math.sin(wd * t));
      };
    }
    var springs = {
      pop: springFn(0.62, 1.9),
      snap: springFn(0.80, 2.8),
      glide: springFn(1.00, 1.7)
    };
    return {
      dur: DURATIONS,
      ease: {
        standard: cubic(0.2, 0, 0, 1),
        emphDecel: cubic(0.05, 0.7, 0.1, 1),
        emphAccel: cubic(0.3, 0, 0.8, 0.15),
        emphasized: emphasized,
        cubic: cubic
      },
      spring: function (name, t) {
        var fn = springs[name] || springs.snap;
        return fn(t);
      },
      springFn: springFn,
      source: 'm3kit-fallback'
    };
  }

  var motion = (root.CueLib && root.CueLib.Ease)
    ? {
        dur: DURATIONS,
        ease: root.CueLib.Ease.Motion.ease,
        spring: root.CueLib.Ease.spring,
        springFn: root.CueLib.Ease.springFn,
        source: 'cuelib/ease.js'
      }
    : fallbackMotion();

  /* ============================================================ *
   * 4) UI — componentes M3. CSS en em (base 16px): en video, una card
   *    setea fontSize en cqw del wrapper y el componente escala entero.
   *    Colores: SOLO var(--md-sys-color-*). Sombras: elevation tokens.
   *    Transiciones/hover SOLO dentro de [data-m3-interactive] (una página
   *    interactiva puede pedirlo; el stage determinista de cuelib nunca).
   * ============================================================ */

  var ICONS = {
    check: 'M20 6L9 17l-5-5',
    close: 'M18 6L6 18M6 6l12 12',
    bolt: 'M13 2L3 14h7l-1 8 10-12h-7l1-8z',
    bulb: 'M9 21h6M10 18c0-1.2-.3-2-1.1-2.8A6 6 0 1 1 18 9a6 6 0 0 1-1.9 4.2c-.8.8-1.1 1.6-1.1 2.8M9 18h6',
    star: 'M12 2.5l2.9 6 6.6.9-4.8 4.6 1.2 6.5-5.9-3.2-5.9 3.2 1.2-6.5L2.5 9.4l6.6-.9 2.9-6z',
    alert: 'M12 3L2 20h20L12 3zm0 7v5m0 3v.5',
    info: 'M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zM12 10v6m0-9.5v.5',
    arrow: 'M5 12h14m-6-6l6 6-6 6',
    play: 'M8 5.5v13l11-6.5-11-6.5z',
    heart: 'M12 20.5C7.4 16.4 3.5 13.4 3.5 9.4A4.7 4.7 0 0 1 12 6.9a4.7 4.7 0 0 1 8.5 2.5c0 4-3.9 7-8.5 11.1z',
    plus: 'M12 5v14M5 12h14',
    target: 'M12 3v3m0 12v3M3 12h3m12 0h3M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8z',
    flag: 'M5 21V4m0 1h12.5L15 9l2.5 4H5',
    refresh: 'M20 11A8 8 0 0 0 6 6.5L4 8.5M4 13a8 8 0 0 0 14 4.5l2-2M4 5v4h4m12 10v-4h-4',
    north: 'M12 19V5m-6 6l6-6 6 6',
    south: 'M12 5v14m6-6l-6 6-6-6'
  };

  function el(tag, cls, text) {
    var e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text != null) e.textContent = text;
    return e;
  }

  function svgIcon(name, cls) {
    var NS = 'http://www.w3.org/2000/svg';
    var svg = document.createElementNS(NS, 'svg');
    svg.setAttribute('viewBox', '0 0 24 24');
    svg.setAttribute('aria-hidden', 'true');
    svg.setAttribute('class', 'm3-ico' + (cls ? ' ' + cls : ''));
    var path = document.createElementNS(NS, 'path');
    path.setAttribute('d', ICONS[name] || ICONS.check);
    svg.appendChild(path);
    return svg;
  }

  var UI_CSS = [
    '/* m3kit UI — componentes M3. Solo tokens del sistema; métricas del spec en em. */',
    ':root {',
    '  /* Motion tokens (valores oficiales M3; animación solo en modo interactivo) */',
    '  --m3-dur-short4: 200ms; --m3-dur-medium1: 250ms; --m3-dur-medium2: 300ms;',
    '  --m3-dur-long2: 500ms;',
    '  --m3-ease-standard: cubic-bezier(0.2, 0, 0, 1);',
    '  --m3-ease-emph-decel: cubic-bezier(0.05, 0.7, 0.1, 1);',
    '  --m3-ease-emph-accel: cubic-bezier(0.3, 0, 0.8, 0.15);',
    '}',
    '',
    '.m3-ico { width: 1.25em; height: 1.25em; stroke: currentColor; fill: none;',
    '  stroke-width: 2; stroke-linecap: round; stroke-linejoin: round; flex: none;',
    '  vertical-align: middle; }',
    '',
    '/* ---------- state layer: overlay con currentColor, opacidad de tokens ---------- */',
    '.m3-touchable { position: relative; overflow: hidden; }',
    '.m3-touchable::before { content: ""; position: absolute; inset: 0;',
    '  border-radius: inherit; background: currentColor; opacity: 0; pointer-events: none; }',
    '[data-m3-interactive] .m3-touchable:hover::before { opacity: var(--md-sys-state-hover-state-layer-opacity, 0.08); }',
    '[data-m3-interactive] .m3-touchable:active::before { opacity: var(--md-sys-state-pressed-state-layer-opacity, 0.10); }',
    '[data-m3-interactive] .m3-touchable { transition: background-color var(--m3-dur-short4) var(--m3-ease-standard),',
    '  color var(--m3-dur-short4) var(--m3-ease-standard), box-shadow var(--m3-dur-medium2) var(--m3-ease-standard); }',
    '',
    '/* ---------- Botones (40dp, radio full, label-large) ---------- */',
    '.m3-btn { position: relative; overflow: hidden; display: inline-flex; align-items: center;',
    '  gap: 0.5em; height: 2.5em; padding: 0 1.5em; border: none; border-radius: var(--md-sys-shape-corner-full, 9999px);',
    '  font: var(--md-sys-typescale-label-large, 500 0.875em/1.43 var(--md-ref-typeface-plain, inherit));',
    '  letter-spacing: var(--md-sys-typescale-label-large-letter-spacing, 0.1px); cursor: pointer;',
    '  background: transparent; color: var(--md-sys-color-on-surface, inherit); }',
    '.m3-btn--filled { background: var(--md-sys-color-primary); color: var(--md-sys-color-on-primary); }',
    '.m3-btn--elevated { background: var(--md-sys-color-surface-container-low); color: var(--md-sys-color-primary);',
    '  box-shadow: var(--md-sys-elevation-level1); }',
    '.m3-btn--tonal { background: var(--md-sys-color-secondary-container); color: var(--md-sys-color-on-secondary-container); }',
    '.m3-btn--outlined { box-shadow: inset 0 0 0 1px var(--md-sys-color-outline); color: var(--md-sys-color-primary); background: transparent; }',
    '.m3-btn--text { padding: 0 0.75em; color: var(--md-sys-color-primary); background: transparent; }',
    '.m3-btn.is-disabled { background: color-mix(in oklab, var(--md-sys-color-on-surface) 12%, transparent);',
    '  color: color-mix(in oklab, var(--md-sys-color-on-surface) 38%, transparent); box-shadow: none; cursor: default; }',
    '',
    '/* ---------- FAB ---------- */',
    '.m3-fab { width: 3.5em; height: 3.5em; display: inline-flex; align-items: center; justify-content: center;',
    '  border: none; cursor: pointer; border-radius: var(--md-sys-shape-corner-large, 16px);',
    '  background: var(--md-sys-color-primary-container); color: var(--md-sys-color-on-primary-container);',
    '  box-shadow: var(--md-sys-elevation-level3); }',
    '.m3-fab .m3-ico { width: 1.5em; height: 1.5em; }',
    '.m3-fab--small { width: 2.5em; height: 2.5em; border-radius: var(--md-sys-shape-corner-medium, 12px); }',
    '.m3-fab--extended { width: auto; padding: 0 1.25em; gap: 0.75em; }',
    '',
    '/* ---------- Cards (12dp) ---------- */',
    '.m3-card { border-radius: var(--md-sys-shape-corner-medium, 12px); padding: 1em;',
    '  color: var(--md-sys-color-on-surface); }',
    '.m3-card--elevated { background: var(--md-sys-color-surface-container-low); box-shadow: var(--md-sys-elevation-level1); }',
    '.m3-card--filled { background: var(--md-sys-color-surface-container-highest); }',
    '.m3-card--outlined { background: var(--md-sys-color-surface); box-shadow: inset 0 0 0 1px var(--md-sys-color-outline-variant); }',
    '',
    '/* ---------- Chips (32dp, radio 8dp, borde 1dp outline) ---------- */',
    '.m3-chip { position: relative; overflow: hidden; display: inline-flex; align-items: center; gap: 0.5em;',
    '  height: 2em; padding: 0 1em; border-radius: var(--md-sys-shape-corner-small, 8px); cursor: pointer;',
    '  background: transparent; color: var(--md-sys-color-on-surface-variant);',
    '  box-shadow: inset 0 0 0 1px var(--md-sys-color-outline); border: none;',
    '  font: var(--md-sys-typescale-label-large, 500 0.875em/1.43 var(--md-ref-typeface-plain, inherit)); }',
    '.m3-chip__check { display: inline-flex; width: 0; opacity: 0; transition: none; }',
    '.m3-chip__check .m3-ico { width: 1.125em; height: 1.125em; }',
    '.m3-chip.is-selected { background: var(--md-sys-color-secondary-container); color: var(--md-sys-color-on-secondary-container);',
    '  box-shadow: none; }',
    '.m3-chip.is-selected .m3-chip__check { width: 1.125em; opacity: 1; }',
    '[data-m3-interactive] .m3-chip.is-selected .m3-chip__check { transition: width var(--m3-dur-short4) var(--m3-ease-emph-decel), opacity var(--m3-dur-short4) var(--m3-ease-standard); }',
    '',
    '/* ---------- Badge ---------- */',
    '.m3-badge { display: inline-flex; align-items: center; justify-content: center; min-width: 0.375em; height: 0.375em;',
    '  border-radius: var(--md-sys-shape-corner-full, 9999px); background: var(--md-sys-color-error); }',
    '.m3-badge--large { min-width: 1em; height: 1em; padding: 0 0.25em;',
    '  font: var(--md-sys-typescale-label-small, 500 0.6875em/1.45 var(--md-ref-typeface-plain, inherit));',
    '  color: var(--md-sys-color-on-error); }',
    '',
    '/* ---------- Progreso lineal (4dp, gap 4dp, stop dot 4dp) ---------- */',
    '.m3-progress { position: relative; height: 0.25em; border-radius: var(--md-sys-shape-corner-full, 9999px);',
    '  background: var(--md-sys-color-surface-container-highest); overflow: hidden; }',
    '.m3-progress__bar { position: absolute; left: 0; top: 0; bottom: 0; width: 0;',
    '  border-radius: var(--md-sys-shape-corner-full, 9999px); background: var(--md-sys-color-primary); }',
    '.m3-progress__dot { position: absolute; top: 50%; width: 0.25em; height: 0.25em; margin-top: -0.125em;',
    '  border-radius: 50%; background: var(--md-sys-color-primary); left: 0.25em; }',
    '',
    '/* ---------- Anillo de progreso ---------- */',
    '.m3-ring { position: relative; display: inline-flex; }',
    '.m3-ring svg { display: block; width: 100%; height: 100%; }',
    '.m3-ring__center { position: absolute; inset: 0; display: flex; flex-direction: column;',
    '  align-items: center; justify-content: center; text-align: center; }',
    '',
    '/* ---------- Switch (52x32dp) ---------- */',
    '.m3-switch { position: relative; width: 3.25em; height: 2em; border-radius: var(--md-sys-shape-corner-full, 9999px);',
    '  border: 2px solid var(--md-sys-color-outline); background: var(--md-sys-color-surface-container-highest);',
    '  cursor: pointer; padding: 0; }',
    '.m3-switch__thumb { position: absolute; top: 50%; left: 0.25em; width: 1em; height: 1em; margin-top: -0.5em;',
    '  border-radius: 50%; background: var(--md-sys-color-outline); display: flex; align-items: center; justify-content: center; }',
    '.m3-switch__check { display: none; width: 0.75em; height: 0.75em; }',
    '.m3-switch__check .m3-ico { width: 0.75em; height: 0.75em; stroke-width: 3; }',
    '.m3-switch.is-on { background: var(--md-sys-color-primary); border-color: var(--md-sys-color-primary); }',
    '.m3-switch.is-on .m3-switch__thumb { left: auto; right: 0.25em; width: 1.5em; height: 1.5em; margin-top: -0.75em;',
    '  background: var(--md-sys-color-on-primary); color: var(--md-sys-color-primary); }',
    '.m3-switch.is-on .m3-switch__check { display: flex; }',
    '[data-m3-interactive] .m3-switch__thumb { transition: left var(--m3-dur-short4) var(--m3-ease-emph-decel),',
    '  right var(--m3-dur-short4) var(--m3-ease-emph-decel), width var(--m3-dur-short4) var(--m3-ease-emph-decel),',
    '  height var(--m3-dur-short4) var(--m3-ease-emph-decel), background-color var(--m3-dur-short4) var(--m3-ease-standard); }',
    '',
    '/* ---------- Slider (track 4dp, thumb 20dp, stops) ---------- */',
    '.m3-slider { position: relative; height: 2em; display: flex; align-items: center; cursor: pointer; }',
    '.m3-slider__track { position: relative; width: 100%; height: 0.25em; border-radius: var(--md-sys-shape-corner-full, 9999px);',
    '  background: var(--md-sys-color-surface-container-highest); }',
    '.m3-slider__fill { position: absolute; left: 0; top: 0; bottom: 0; width: 0;',
    '  border-radius: var(--md-sys-shape-corner-full, 9999px); background: var(--md-sys-color-primary); }',
    '.m3-slider__stop { position: absolute; top: 50%; width: 0.125em; height: 0.125em; margin-top: -0.0625em;',
    '  border-radius: 50%; background: var(--md-sys-color-on-surface-variant); }',
    '.m3-slider__stop--l { left: 0; } .m3-slider__stop--r { right: 0; }',
    '.m3-slider__thumb { position: absolute; top: 50%; left: 0; width: 1.25em; height: 1.25em; margin: -0.625em 0 0 -0.625em;',
    '  border-radius: 50%; background: var(--md-sys-color-primary); display: flex; align-items: center; justify-content: center; }',
    '.m3-slider__knob { width: 0.375em; height: 0.375em; border-radius: 50%; background: var(--md-sys-color-on-primary); }',
    '[data-m3-interactive] .m3-slider__thumb { transition: left var(--m3-dur-short4) var(--m3-ease-standard); }',
    '',
    '/* ---------- Banner ---------- */',
    '.m3-banner { background: var(--md-sys-color-surface-container-highest); color: var(--md-sys-color-on-surface);',
    '  border-radius: var(--md-sys-shape-corner-extra-small, 4px); overflow: hidden; }',
    '.m3-banner__row { display: flex; gap: 1em; align-items: flex-start; padding: 1em; }',
    '.m3-banner__icon { color: var(--md-sys-color-on-surface-variant); margin-top: 0.125em; }',
    '.m3-banner__body { flex: 1; font: var(--md-sys-typescale-body-medium, 400 0.875em/1.43 var(--md-ref-typeface-plain, inherit)); }',
    '.m3-banner__divider { height: 1px; background: var(--md-sys-color-outline-variant); }',
    '.m3-banner__actions { display: flex; justify-content: flex-end; gap: 0.5em; padding: 0.5em 0.75em 0.75em; }',
    '',
    '/* ---------- List item ---------- */',
    '.m3-list-item { display: flex; align-items: center; gap: 1em; min-height: 3.5em; padding: 0.5em 1em;',
    '  border-radius: var(--md-sys-shape-corner-medium, 12px); color: var(--md-sys-color-on-surface); }',
    '.m3-list-item__lead { width: 2.5em; height: 2.5em; border-radius: 50%; flex: none; display: flex;',
    '  align-items: center; justify-content: center; background: var(--md-sys-color-surface-container-highest);',
    '  color: var(--md-sys-color-on-surface-variant);',
    '  font: var(--md-sys-typescale-label-medium, 500 0.75em/1.33 var(--md-ref-typeface-plain, inherit)); }',
    '.m3-list-item__text { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 0.125em; }',
    '.m3-list-item__title { font: var(--md-sys-typescale-body-large, 400 1em/1.5 var(--md-ref-typeface-plain, inherit)); }',
    '.m3-list-item__sup { font: var(--md-sys-typescale-body-medium, 400 0.875em/1.43 var(--md-ref-typeface-plain, inherit));',
    '  color: var(--md-sys-color-on-surface-variant); }',
    '.m3-list-item__trail { color: var(--md-sys-color-on-surface-variant);',
    '  font: var(--md-sys-typescale-label-large, 500 0.875em/1.43 var(--md-ref-typeface-plain, inherit)); }',
    '',
    '/* ---------- Snackbar / Tooltip ---------- */',
    '.m3-snackbar { display: inline-flex; align-items: center; gap: 1.5em; min-height: 3em; padding: 0.75em 1em;',
    '  border-radius: var(--md-sys-shape-corner-extra-small, 4px); background: var(--md-sys-color-inverse-surface);',
    '  color: var(--md-sys-color-inverse-on-surface);',
    '  font: var(--md-sys-typescale-body-medium, 400 0.875em/1.43 var(--md-ref-typeface-plain, inherit)); }',
    '.m3-snackbar__action { color: var(--md-sys-color-inverse-primary); font-weight: 500; cursor: pointer;',
    '  font: var(--md-sys-typescale-label-large, 500 0.875em/1.43 var(--md-ref-typeface-plain, inherit)); }',
    '.m3-tooltip { display: inline-block; padding: 0.25em 0.5em; border-radius: var(--md-sys-shape-corner-extra-small, 4px);',
    '  background: var(--md-sys-color-inverse-surface); color: var(--md-sys-color-inverse-on-surface);',
    '  font: var(--md-sys-typescale-body-small, 400 0.75em/1.33 var(--md-ref-typeface-plain, inherit)); }',
    '',
    '/* ---------- Dialog (28dp) ---------- */',
    '.m3-dialog { max-width: 20em; padding: 1.5em; border-radius: var(--md-sys-shape-corner-extra-large, 28px);',
    '  background: var(--md-sys-color-surface-container-high); color: var(--md-sys-color-on-surface); }',
    '.m3-dialog__icon { color: var(--md-sys-color-secondary); margin-bottom: 1em; }',
    '.m3-dialog__icon .m3-ico { width: 1.5em; height: 1.5em; }',
    '.m3-dialog__title { margin: 0 0 1em; font: var(--md-sys-typescale-headline-small, 400 1.5em/1.33 var(--md-ref-typeface-brand, inherit)); }',
    '.m3-dialog__body { margin: 0 0 1.5em; font: var(--md-sys-typescale-body-medium, 400 0.875em/1.43 var(--md-ref-typeface-plain, inherit));',
    '  color: var(--md-sys-color-on-surface-variant); }',
    '.m3-dialog__actions { display: flex; justify-content: flex-end; gap: 0.5em; }',
    '',
    '/* ---------- Segmented button ---------- */',
    '.m3-seg { display: inline-flex; border-radius: var(--md-sys-shape-corner-full, 9999px); overflow: hidden;',
    '  box-shadow: inset 0 0 0 1px var(--md-sys-color-outline); }',
    '.m3-seg__opt { position: relative; overflow: hidden; display: inline-flex; align-items: center; gap: 0.375em;',
    '  height: 2.5em; padding: 0 1.25em; border: none; cursor: pointer; background: transparent;',
    '  color: var(--md-sys-color-on-surface);',
    '  font: var(--md-sys-typescale-label-large, 500 0.875em/1.43 var(--md-ref-typeface-plain, inherit)); }',
    '.m3-seg__opt + .m3-seg__opt { box-shadow: inset 1px 0 0 var(--md-sys-color-outline); }',
    '.m3-seg__opt.is-selected { background: var(--md-sys-color-secondary-container); color: var(--md-sys-color-on-secondary-container); }',
    '.m3-seg__check { display: none; width: 1em; height: 1em; }',
    '.m3-seg__opt.is-selected .m3-seg__check { display: inline-flex; }',
    '',
    '/* ---------- Divider ---------- */',
    '.m3-divider { height: 1px; background: var(--md-sys-color-outline-variant); border: none; margin: 0; }',
    '.m3-divider--inset { margin-left: 4.5em; }',
    '',
    '/* ---------- Especimen tipográfico ---------- */',
    '.m3-specimen { display: flex; flex-direction: column; gap: 1em; color: var(--md-sys-color-on-surface); }',
    '.m3-specimen__row { display: flex; flex-direction: column; gap: 0.125em; }',
    '.m3-specimen__name { font-family: ui-monospace, monospace; font-size: 0.7rem; color: var(--md-sys-color-primary); }',
    '.m3-ts-display-large { font: var(--md-sys-typescale-display-large); letter-spacing: var(--md-sys-typescale-display-large-letter-spacing); }',
    '.m3-ts-display-medium { font: var(--md-sys-typescale-display-medium); letter-spacing: var(--md-sys-typescale-display-medium-letter-spacing); }',
    '.m3-ts-display-small { font: var(--md-sys-typescale-display-small); letter-spacing: var(--md-sys-typescale-display-small-letter-spacing); }',
    '.m3-ts-headline-large { font: var(--md-sys-typescale-headline-large); letter-spacing: var(--md-sys-typescale-headline-large-letter-spacing); }',
    '.m3-ts-headline-medium { font: var(--md-sys-typescale-headline-medium); letter-spacing: var(--md-sys-typescale-headline-medium-letter-spacing); }',
    '.m3-ts-headline-small { font: var(--md-sys-typescale-headline-small); letter-spacing: var(--md-sys-typescale-headline-small-letter-spacing); }',
    '.m3-ts-title-large { font: var(--md-sys-typescale-title-large); letter-spacing: var(--md-sys-typescale-title-large-letter-spacing); }',
    '.m3-ts-title-medium { font: var(--md-sys-typescale-title-medium); letter-spacing: var(--md-sys-typescale-title-medium-letter-spacing); }',
    '.m3-ts-title-small { font: var(--md-sys-typescale-title-small); letter-spacing: var(--md-sys-typescale-title-small-letter-spacing); }',
    '.m3-ts-body-large { font: var(--md-sys-typescale-body-large); letter-spacing: var(--md-sys-typescale-body-large-letter-spacing); }',
    '.m3-ts-body-medium { font: var(--md-sys-typescale-body-medium); letter-spacing: var(--md-sys-typescale-body-medium-letter-spacing); }',
    '.m3-ts-body-small { font: var(--md-sys-typescale-body-small); letter-spacing: var(--md-sys-typescale-body-small-letter-spacing); }',
    '.m3-ts-label-large { font: var(--md-sys-typescale-label-large); letter-spacing: var(--md-sys-typescale-label-large-letter-spacing); }',
    '.m3-ts-label-medium { font: var(--md-sys-typescale-label-medium); letter-spacing: var(--md-sys-typescale-label-medium-letter-spacing); }',
    '.m3-ts-label-small { font: var(--md-sys-typescale-label-small); letter-spacing: var(--md-sys-typescale-label-small-letter-spacing); }'
  ].join('\n');

  var stylesInjected = false;

  function injectStyles() {
    if (stylesInjected || typeof document === 'undefined') return false;
    var id = 'm3-ui';
    var elStyle = document.getElementById(id);
    if (!elStyle) {
      elStyle = document.createElement('style');
      elStyle.id = id;
      document.head.appendChild(elStyle);
    }
    elStyle.textContent = UI_CSS;
    stylesInjected = true;
    return true;
  }

  /* ---------------- Fábricas ---------------- */

  var ui = {
    injectStyles: injectStyles,
    icon: svgIcon,

    /** Botón M3. variant: filled|elevated|tonal|outlined|text */
    button: function (opts) {
      opts = opts || {};
      injectStyles();
      var b = el('button', 'm3-btn m3-touchable m3-btn--' + (opts.variant || 'filled'));
      b.type = 'button';
      if (opts.icon) b.appendChild(svgIcon(opts.icon));
      b.appendChild(el('span', 'm3-btn__label', opts.label || 'Acción'));
      if (opts.disabled) { b.classList.add('is-disabled'); b.disabled = true; }
      return b;
    },

    fab: function (opts) {
      opts = opts || {};
      injectStyles();
      var cls = 'm3-fab m3-touchable';
      if (opts.small) cls += ' m3-fab--small';
      if (opts.label) cls += ' m3-fab--extended';
      var b = el('button', cls);
      b.type = 'button';
      b.appendChild(svgIcon(opts.icon || 'plus'));
      if (opts.label) b.appendChild(el('span', null, opts.label));
      return b;
    },

    /** Card M3. variant: elevated|filled|outlined. pad en em (default 1). */
    card: function (opts) {
      opts = opts || {};
      injectStyles();
      var c = el('div', 'm3-card m3-card--' + (opts.variant || 'elevated'));
      if (opts.pad != null) c.style.padding = opts.pad + 'em';
      if (opts.radius) c.style.borderRadius = opts.radius;
      return c;
    },

    /** Chip M3. filter=true agrega el check de selección. -> {el, set} */
    chip: function (opts) {
      opts = opts || {};
      injectStyles();
      var c = el('button', 'm3-chip m3-touchable' + (opts.filter ? ' m3-chip--filter' : ''));
      c.type = 'button';
      var check = el('span', 'm3-chip__check');
      check.appendChild(svgIcon('check'));
      c.appendChild(check);
      if (opts.leading) c.appendChild(svgIcon(opts.leading));
      c.appendChild(el('span', 'm3-chip__label', opts.label || 'Chip'));
      function set(sel) {
        c.classList.toggle('is-selected', !!sel);
        c.setAttribute('aria-pressed', sel ? 'true' : 'false');
      }
      set(opts.selected);
      return { el: c, set: set };
    },

    badge: function (opts) {
      opts = opts || {};
      injectStyles();
      if (opts.text != null) return el('span', 'm3-badge m3-badge--large', String(opts.text));
      return el('span', 'm3-badge');
    },

    /** Progreso lineal M3 (track + barra + stop dot con gap). -> {el, set} */
    progress: function (opts) {
      opts = opts || {};
      injectStyles();
      var p = el('div', 'm3-progress');
      var bar = el('div', 'm3-progress__bar');
      var dot = el('div', 'm3-progress__dot');
      p.appendChild(bar); p.appendChild(dot);
      function set(v) {
        var f = clamp(Number(v) || 0, 0, 1);
        bar.style.width = (f * 100).toFixed(2) + '%';
        dot.style.left = 'calc(' + (f * 100).toFixed(2) + '% + 0.25em)';
        dot.style.opacity = f <= 0 ? '0' : '1';
      }
      set(opts.value != null ? opts.value : 0);
      return { el: p, set: set };
    },

    /** Anillo de progreso M3 (track + arco con gap + stop dot). -> {el, set} */
    ring: function (opts) {
      opts = opts || {};
      injectStyles();
      var NS = 'http://www.w3.org/2000/svg';
      var wrapEl = el('div', 'm3-ring');
      var center = el('div', 'm3-ring__center');
      var size = opts.size || 100; /* viewBox cuadrado; el ancho real lo da el CSS */
      var svg = document.createElementNS(NS, 'svg');
      svg.setAttribute('viewBox', '0 0 100 100');
      var R = 46, C = 2 * Math.PI * R;
      var track = document.createElementNS(NS, 'circle');
      track.setAttribute('cx', '50'); track.setAttribute('cy', '50'); track.setAttribute('r', String(R));
      track.setAttribute('fill', 'none');
      track.setAttribute('stroke', 'var(--md-sys-color-surface-container-highest)');
      track.setAttribute('stroke-width', '8');
      var act = document.createElementNS(NS, 'circle');
      act.setAttribute('cx', '50'); act.setAttribute('cy', '50'); act.setAttribute('r', String(R));
      act.setAttribute('fill', 'none');
      act.setAttribute('stroke', 'var(--md-sys-color-primary)');
      act.setAttribute('stroke-width', '8');
      act.setAttribute('stroke-linecap', 'round');
      act.setAttribute('transform', 'rotate(-90 50 50)');
      var dot = document.createElementNS(NS, 'circle');
      dot.setAttribute('r', '4');
      dot.setAttribute('fill', 'var(--md-sys-color-primary)');
      dot.setAttribute('opacity', '0');
      svg.appendChild(track); svg.appendChild(act); svg.appendChild(dot);
      wrapEl.appendChild(svg);
      wrapEl.appendChild(center);
      var GAP_FRAC = 0.04; /* gap fijo entre arco y stop dot (spec M3) */
      function set(v) {
        var frac = clamp(Number(v) || 0, 0, 1);
        var arcLen = Math.max(0, C * frac - C * GAP_FRAC * (frac > 0 ? 1 : 0));
        act.setAttribute('stroke-dasharray', arcLen.toFixed(3) + ' ' + (C - arcLen).toFixed(3));
        if (frac > 0 && frac < 1) {
          var ang = (-90 + 360 * frac) * Math.PI / 180;
          dot.setAttribute('cx', (50 + R * Math.cos(ang)).toFixed(3));
          dot.setAttribute('cy', (50 + R * Math.sin(ang)).toFixed(3));
          dot.setAttribute('opacity', '1');
        } else {
          dot.setAttribute('opacity', '0');
        }
      }
      set(opts.value != null ? opts.value : 0);
      return { el: wrapEl, center: center, set: set };
    },

    /** Switch M3 (52x32). -> {el, set} */
    switchEl: function (opts) {
      opts = opts || {};
      injectStyles();
      var s = el('button', 'm3-switch m3-touchable');
      s.type = 'button';
      s.setAttribute('role', 'switch');
      var thumb = el('span', 'm3-switch__thumb');
      var check = el('span', 'm3-switch__check');
      check.appendChild(svgIcon('check'));
      thumb.appendChild(check);
      s.appendChild(thumb);
      function set(on) {
        s.classList.toggle('is-on', !!on);
        s.setAttribute('aria-checked', on ? 'true' : 'false');
      }
      set(opts.on);
      return { el: s, set: set };
    },

    /** Slider M3 (track 4dp + thumb 20dp + stops). -> {el, set} */
    slider: function (opts) {
      opts = opts || {};
      injectStyles();
      var min = opts.min || 0, max = (opts.max == null ? 100 : opts.max);
      var s = el('div', 'm3-slider');
      var track = el('div', 'm3-slider__track');
      var fill = el('div', 'm3-slider__fill');
      var stopL = el('span', 'm3-slider__stop m3-slider__stop--l');
      var stopR = el('span', 'm3-slider__stop m3-slider__stop--r');
      var thumb = el('div', 'm3-slider__thumb');
      thumb.appendChild(el('span', 'm3-slider__knob'));
      track.appendChild(fill); track.appendChild(stopL); track.appendChild(stopR);
      s.appendChild(track); s.appendChild(thumb);
      function set(v) {
        var f = clamp((Number(v) - min) / ((max - min) || 1), 0, 1);
        fill.style.width = (f * 100).toFixed(2) + '%';
        thumb.style.left = (f * 100).toFixed(2) + '%';
      }
      set(opts.value != null ? opts.value : min);
      return { el: s, set: set };
    },

    /** Banner M3: icono + cuerpo + divisor + acción. */
    banner: function (opts) {
      opts = opts || {};
      injectStyles();
      var b = el('div', 'm3-banner');
      var row = el('div', 'm3-banner__row');
      var ico = el('span', 'm3-banner__icon');
      ico.appendChild(svgIcon(opts.icon || 'bulb'));
      row.appendChild(ico);
      row.appendChild(el('div', 'm3-banner__body', opts.body || ''));
      b.appendChild(row);
      if (opts.action) {
        b.appendChild(el('div', 'm3-banner__divider'));
        var acts = el('div', 'm3-banner__actions');
        acts.appendChild(ui.button({ label: opts.action, variant: 'text' }));
        b.appendChild(acts);
      }
      return b;
    },

    /** List item M3. leading: {icon} | {text}; trailing: string. */
    listItem: function (opts) {
      opts = opts || {};
      injectStyles();
      var li = el('div', 'm3-list-item m3-touchable');
      var lead = el('span', 'm3-list-item__lead');
      if (opts.leading && opts.leading.icon) lead.appendChild(svgIcon(opts.leading.icon));
      else lead.textContent = (opts.leading && opts.leading.text) || '';
      li.appendChild(lead);
      var text = el('span', 'm3-list-item__text');
      text.appendChild(el('span', 'm3-list-item__title', opts.title || ''));
      if (opts.supporting) text.appendChild(el('span', 'm3-list-item__sup', opts.supporting));
      li.appendChild(text);
      if (opts.trailing) li.appendChild(el('span', 'm3-list-item__trail', String(opts.trailing)));
      return li;
    },

    snackbar: function (opts) {
      opts = opts || {};
      injectStyles();
      var s = el('div', 'm3-snackbar');
      s.appendChild(el('span', 'm3-snackbar__text', opts.text || ''));
      if (opts.action) s.appendChild(el('span', 'm3-snackbar__action', opts.action));
      return s;
    },

    tooltip: function (opts) {
      opts = opts || {};
      injectStyles();
      return el('div', 'm3-tooltip', opts.text || '');
    },

    dialog: function (opts) {
      opts = opts || {};
      injectStyles();
      var d = el('div', 'm3-dialog');
      if (opts.icon) {
        var ico = el('div', 'm3-dialog__icon');
        ico.appendChild(svgIcon(opts.icon));
        d.appendChild(ico);
      }
      if (opts.title) d.appendChild(el('h3', 'm3-dialog__title', opts.title));
      if (opts.body) d.appendChild(el('p', 'm3-dialog__body', opts.body));
      var acts = el('div', 'm3-dialog__actions');
      (opts.actions || []).forEach(function (a) {
        acts.appendChild(ui.button({ label: a, variant: 'text' }));
      });
      d.appendChild(acts);
      return d;
    },

    /** Segmented button. options: [labels]. -> {el, set} */
    segmented: function (opts) {
      opts = opts || {};
      injectStyles();
      var seg = el('div', 'm3-seg');
      seg.setAttribute('role', 'group');
      var optsEls = [];
      (opts.options || []).forEach(function (label, i) {
        var b = el('button', 'm3-seg__opt m3-touchable');
        b.type = 'button';
        var check = el('span', 'm3-seg__check');
        check.appendChild(svgIcon('check'));
        b.appendChild(check);
        b.appendChild(el('span', null, label));
        seg.appendChild(b);
        optsEls.push(b);
      });
      function set(i) {
        optsEls.forEach(function (b, j) { b.classList.toggle('is-selected', j === i); });
      }
      set(opts.selected != null ? opts.selected : -1);
      return { el: seg, set: set };
    },

    divider: function (opts) {
      opts = opts || {};
      injectStyles();
      return el('div', 'm3-divider' + (opts.inset ? ' m3-divider--inset' : ''));
    },

    /** Especimen de la escala tipográfica (15 estilos). */
    typescale: function (sample) {
      injectStyles();
      var txt = sample || 'Disciplina';
      var box = el('div', 'm3-specimen');
      Object.keys(TYPE_SCALE).forEach(function (name) {
        var row = el('div', 'm3-specimen__row');
        row.appendChild(el('span', 'm3-specimen__name', name));
        row.appendChild(el('span', 'm3-ts-' + kebab(name), txt));
        box.appendChild(row);
      });
      return box;
    }
  };


  /* Fábricas planas (M3Kit.chip) Y namespaced (M3Kit.ui.chip): mismas funciones. */
  var M3Kit = {
    version: VERSION,
    tokens: tokens,
    ui: ui,
    motion: motion,
    TYPE_SCALE: TYPE_SCALE,
    SHAPE: SHAPE,
    ELEVATION: ELEVATION,
    STATE: STATE,
    DURATIONS: DURATIONS
  };
  Object.keys(ui).forEach(function (k) {
    if (M3Kit[k] == null) M3Kit[k] = ui[k];
  });

  return M3Kit;
});
