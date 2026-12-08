/**
 * ease.js — CueLib.Ease: motor matemático de movimiento para cards seek(t).
 *
 * Todo es función pura del tiempo: mismo t, mismo valor, siempre. Sin estado,
 * sin rAF, sin CSS transitions. Base matemática:
 *
 *   - Familia completa de easings de Robert Penner (equations canónicas,
 *     licencia MIT / BSD-3cl de Robert Penner; reimplementación propia).
 *   - Curvas cúbicas de bezier resueltas por Newton-Raphson con respaldo de
 *     bisección, incluida la curva M3 "emphasized" de DOS segmentos cúbicos
 *     tal como la define el pathInterpolator de Android:
 *       M 0,0 C 0.05,0 0.133333,0.06 0.166666,0.4 C 0.208333,0.82 0.25,1 1,1
 *     (specs públicas en m3.material.io, "Easing and duration").
 *   - Resortes (springs) en forma cerrada subamortiguada:
 *       x(t) = 1 - e^(-zeta*wn*t) * (cos(wd*t) + (zeta*wn/wd)*sin(wd*t))
 *       wd = wn*sqrt(1-zeta^2),  wn = 2*pi*f
 *     El overshoot máximo es e^(-zeta*pi/sqrt(1-zeta^2)), así que zeta fija
 *     el rebote y f la velocidad de asentamiento. Presets:
 *       pop   zeta=0.62 f=1.9  (~8.4% de overshoot, pop juguetón)
 *       snap  zeta=0.80 f=2.8  (~1.5%, corrección firme)
 *       glide zeta=1.00 f=1.7  (crítico, sin overshoot)
 *   - RNG con seed (mulberry32) para cualquier detalle orgánico determinista.
 *
 * API:
 *   C.Ease.outCubic(p) ...           familia Penner (p en [0,1])
 *   C.Ease.standard(p)               M3 standard        cubic-bezier(.2,0,0,1)
 *   C.Ease.emphDecel(p)              M3 emphasized-decelerate (.05,.7,.1,1)
 *   C.Ease.emphAccel(p)              M3 emphasized-accelerate (.3,0,.8,.15)
 *   C.Ease.emphasized(p)             M3 emphasized (2 segmentos)
 *   C.Ease.spring('pop'|'snap'|'glide', t)   resorte desde 0 hacia 1
 *   C.Ease.springFn(zeta, f)         resorte paramétrico
 *   C.Ease.seg(t, t0, dur, fn)       progreso easing de un segmento [t0,t0+dur]
 *   C.Ease.between(t, t0, t1)        0->1->0 con envelope de coseno (hold suave)
 *   C.Ease.stagger(i, base, step)    retardo por índice (base + i*step)
 *   C.Ease.pulse(t, t0, period)      0->1->0 de seno (media onda) por período
 *   C.Ease.wobble(seed)              rng determinista en [0,1)
 *   C.Motion.dur                     duraciones M3 en segundos
 */
(function (root) {
  'use strict';

  function clamp(v, a, b) { return Math.min(b, Math.max(a, v)); }

  /* ---------- Penner (MIT/BSD-3cl, equations canónicas) ---------- */
  var c1 = 1.70158, c2 = c1 * 1.525, c3 = c1 + 1, c4 = (2 * Math.PI) / 3, c5 = (2 * Math.PI) / 4.5;

  var E = {
    linear: function (p) { return clamp(p, 0, 1); },

    quadIn: function (p) { p = clamp(p, 0, 1); return p * p; },
    quadOut: function (p) { p = clamp(p, 0, 1); return 1 - (1 - p) * (1 - p); },
    quadInOut: function (p) { p = clamp(p, 0, 1); return p < 0.5 ? 2 * p * p : 1 - Math.pow(-2 * p + 2, 2) / 2; },

    cubicIn: function (p) { p = clamp(p, 0, 1); return p * p * p; },
    cubicOut: function (p) { p = clamp(p, 0, 1); return 1 - Math.pow(1 - p, 3); },
    cubicInOut: function (p) { p = clamp(p, 0, 1); return p < 0.5 ? 4 * p * p * p : 1 - Math.pow(-2 * p + 2, 3) / 2; },

    quartIn: function (p) { p = clamp(p, 0, 1); return p * p * p * p; },
    quartOut: function (p) { p = clamp(p, 0, 1); return 1 - Math.pow(1 - p, 4); },
    quartInOut: function (p) { p = clamp(p, 0, 1); return p < 0.5 ? 8 * p * p * p * p : 1 - Math.pow(-2 * p + 2, 4) / 2; },

    quintIn: function (p) { p = clamp(p, 0, 1); return p * p * p * p * p; },
    quintOut: function (p) { p = clamp(p, 0, 1); return 1 - Math.pow(1 - p, 5); },
    quintInOut: function (p) { p = clamp(p, 0, 1); return p < 0.5 ? 16 * p * p * p * p * p : 1 - Math.pow(-2 * p + 2, 5) / 2; },

    sineIn: function (p) { p = clamp(p, 0, 1); return 1 - Math.cos((p * Math.PI) / 2); },
    sineOut: function (p) { p = clamp(p, 0, 1); return Math.sin((p * Math.PI) / 2); },
    sineInOut: function (p) { p = clamp(p, 0, 1); return -(Math.cos(Math.PI * p) - 1) / 2; },

    expoIn: function (p) { p = clamp(p, 0, 1); return p === 0 ? 0 : Math.pow(2, 10 * p - 10); },
    expoOut: function (p) { p = clamp(p, 0, 1); return p === 1 ? 1 : 1 - Math.pow(2, -10 * p); },
    expoInOut: function (p) {
      p = clamp(p, 0, 1);
      if (p === 0 || p === 1) return p;
      return p < 0.5 ? Math.pow(2, 20 * p - 10) / 2 : (2 - Math.pow(2, -20 * p + 10)) / 2;
    },

    circIn: function (p) { p = clamp(p, 0, 1); return 1 - Math.sqrt(1 - p * p); },
    circOut: function (p) { p = clamp(p, 0, 1); return Math.sqrt(1 - Math.pow(p - 1, 2)); },
    circInOut: function (p) {
      p = clamp(p, 0, 1);
      return p < 0.5 ? (1 - Math.sqrt(1 - Math.pow(2 * p, 2))) / 2 : (Math.sqrt(1 - Math.pow(-2 * p + 2, 2)) + 1) / 2;
    },

    backIn: function (p, s) { p = clamp(p, 0, 1); var k = s || c1; return (k + 1) * p * p * p - k * p * p; },
    backOut: function (p, s) { p = clamp(p, 0, 1); var k = s || c1; return 1 + (k + 1) * Math.pow(p - 1, 3) + k * Math.pow(p - 1, 2); },
    backInOut: function (p, s) {
      p = clamp(p, 0, 1); var k = (s || c1) * 1.525;
      return p < 0.5
        ? (Math.pow(2 * p, 2) * ((k + 1) * 2 * p - k)) / 2
        : (Math.pow(2 * p - 2, 2) * ((k + 1) * (2 * p - 2) + k) + 2) / 2;
    },

    elasticIn: function (p) {
      p = clamp(p, 0, 1);
      if (p === 0 || p === 1) return p;
      return -Math.pow(2, 10 * p - 10) * Math.sin((p * 10 - 10.75) * c4);
    },
    elasticOut: function (p) {
      p = clamp(p, 0, 1);
      if (p === 0 || p === 1) return p;
      return Math.pow(2, -10 * p) * Math.sin((p * 10 - 0.75) * c4) + 1;
    },
    elasticInOut: function (p) {
      p = clamp(p, 0, 1);
      if (p === 0 || p === 1) return p;
      return p < 0.5
        ? -(Math.pow(2, 20 * p - 10) * Math.sin((20 * p - 11.125) * c5)) / 2
        : (Math.pow(2, -20 * p + 10) * Math.sin((20 * p - 11.125) * c5)) / 2 + 1;
    },

    bounceOut: function (p) {
      p = clamp(p, 0, 1);
      var n1 = 7.5625, d1 = 2.75;
      if (p < 1 / d1) return n1 * p * p;
      if (p < 2 / d1) return n1 * (p -= 1.5 / d1) * p + 0.75;
      if (p < 2.5 / d1) return n1 * (p -= 2.25 / d1) * p + 0.9375;
      return n1 * (p -= 2.625 / d1) * p + 0.984375;
    },
    bounceIn: function (p) { return 1 - E.bounceOut(1 - clamp(p, 0, 1)); },
    bounceInOut: function (p) {
      p = clamp(p, 0, 1);
      return p < 0.5 ? (1 - E.bounceOut(1 - 2 * p)) / 2 : (1 + E.bounceOut(2 * p - 1)) / 2;
    }
  };

  /* ---------- bezier cúbica (Newton-Raphson + bisección) ---------- */
  function bezierX(u, x1, x2) {
    var omu = 1 - u;
    return 3 * omu * omu * u * x1 + 3 * omu * u * u * x2 + u * u * u;
  }
  function bezierY(u, y1, y2) { return bezierX(u, y1, y2); }
  function bezierDx(u, x1, x2) {
    var omu = 1 - u;
    return 3 * omu * omu * x1 + 6 * omu * u * (x2 - x1) + 3 * u * u * (1 - x2);
  }

  function solveCubic(x, x1, x2) {
    if (x <= 0) return 0;
    if (x >= 1) return 1;
    var u = x;
    for (var i = 0; i < 8; i++) {
      var err = bezierX(u, x1, x2) - x;
      if (Math.abs(err) < 1e-6) return u;
      var d = bezierDx(u, x1, x2);
      if (Math.abs(d) < 1e-7) break;
      u -= err / d;
      if (u < 0 || u > 1) break;
    }
    /* respaldo bisección */
    var lo = 0, hi = 1;
    u = clamp(u, 0, 1);
    for (var j = 0; j < 30; j++) {
      var mid = (lo + hi) / 2;
      var val = bezierX(mid, x1, x2);
      if (Math.abs(val - x) < 1e-6) return mid;
      if (val < x) lo = mid; else hi = mid;
    }
    return (lo + hi) / 2;
  }

  function cubic(x1, y1, x2, y2) {
    return function (p) {
      p = clamp(p, 0, 1);
      return bezierY(solveCubic(p, x1, x2), y1, y2);
    };
  }

  /* M3 emphasized: 2 segmentos cúbicos (pathInterpolator Android, specs M3).
     Cada segmento se resuelve con controles normalizados a su tramo:
     seg1 x:[0,0.166666] ctrl 0.05/0.166666=0.3, 0.133333/0.166666=0.8
          y:[0,0.4]      ctrl 0/0.4=0,      0.06/0.4=0.15
     seg2 x:[0.166666,1] ctrl 0.041667/0.833334=0.05, 0.083334/0.833334=0.1
          y:[0.4,1]      ctrl 0.42/0.6=0.7,   0.6/0.6=1 */
  var EMP = {
    sx: 0.166666, sx2: 0.833334,
    x1c: [0.3, 0.8], y1c: [0, 0.15],
    x2c: [0.05, 0.1], y2c: [0.7, 1]
  };

  function emphasized(p) {
    p = clamp(p, 0, 1);
    if (p <= 0) return 0;
    if (p >= 1) return 1;
    if (p < EMP.sx) {
      var u = solveCubic(p / EMP.sx, EMP.x1c[0], EMP.x1c[1]);
      return 0.4 * bezierY(u, EMP.y1c[0], EMP.y1c[1]);
    }
    var u2 = solveCubic((p - EMP.sx) / EMP.sx2, EMP.x2c[0], EMP.x2c[1]);
    return 0.4 + 0.6 * bezierY(u2, EMP.y2c[0], EMP.y2c[1]);
  }

  /* ---------- springs en forma cerrada ---------- */
  function springFn(zeta, f) {
    var wn = 2 * Math.PI * f;
    if (zeta >= 1) { /* crítico o sobreamortiguado (usamos crítico) */
      return function (t) {
        t = Math.max(0, t);
        return 1 - (1 + wn * t) * Math.exp(-wn * t);
      };
    }
    var wd = wn * Math.sqrt(1 - zeta * zeta);
    return function (t) {
      t = Math.max(0, t);
      var decay = Math.exp(-zeta * wn * t);
      return 1 - decay * (Math.cos(wd * t) + (zeta * wn / wd) * Math.sin(wd * t));
    };
  }

  var SPRINGS = {
    pop: springFn(0.62, 1.9),
    snap: springFn(0.80, 2.8),
    glide: springFn(1.0, 1.7)
  };
  function spring(name, t) {
    var fn = SPRINGS[name] || SPRINGS.snap;
    return fn(t);
  }

  /* ---------- helpers de composición ---------- */
  function seg(t, t0, dur, fn) {
    if (t == null) t = 0;
    if (t < t0) return fn ? fn(0) : 0;
    var p = clamp((t - t0) / (dur || 1e-6), 0, 1);
    return fn ? fn(p) : p;
  }

  /** Envelope de permanencia: sube 0->1 en `edge` s, aguanta, baja 1->0 en
   *  los últimos `edge` s antes de t1. Ideal para washes y overlays. */
  function between(t, t0, t1, edge) {
    edge = edge || 0.22;
    if (t <= t0 || t >= t1) return 0;
    var inK = clamp((t - t0) / edge, 0, 1);
    var outK = clamp((t1 - t) / edge, 0, 1);
    return Math.min(inK, outK);
  }

  function stagger(i, base, step) { return (base || 0) + i * (step == null ? 0.05 : step); }

  function pulse(t, t0, period) {
    period = period || 1.6;
    if (t < t0) return 0;
    return 0.5 - 0.5 * Math.cos(2 * Math.PI * ((t - t0) / period)); /* 0->1->0 suave */
  }

  /** mulberry32: rng con seed, determinista entre corridas y navegadores. */
  function wobble(seed) {
    var a = (seed >>> 0) || 1;
    return function () {
      a |= 0; a = (a + 0x6D2B79F5) | 0;
      var t = Math.imul(a ^ (a >>> 15), 1 | a);
      t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
      return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
    };
  }

  var Motion = {
    dur: { short: 0.2, med: 0.3, med4: 0.4, long: 0.5, xl: 0.7 },
    ease: {
      standard: cubic(0.2, 0, 0, 1),
      emphDecel: cubic(0.05, 0.7, 0.1, 1),
      emphAccel: cubic(0.3, 0, 0.8, 0.15),
      emphasized: emphasized
    }
  };

  root.CueLib.Ease = E;
  /* nombres M3 al mismo nivel para legibilidad en cards */
  E.standard = Motion.ease.standard;
  E.emphDecel = Motion.ease.emphDecel;
  E.emphAccel = Motion.ease.emphAccel;
  E.emphasized = Motion.ease.emphasized;
  E.cubic = cubic;
  E.spring = spring;
  E.springFn = springFn;
  E.seg = seg;
  E.between = between;
  E.stagger = stagger;
  E.pulse = pulse;
  E.wobble = wobble;
  E.Motion = Motion;
})(window);
