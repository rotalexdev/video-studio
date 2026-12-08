/**
 * sketch.js — CueLib.Sketch: geometría "dibujada a mano" determinista.
 *
 * Genera paths SVG con wobble controlado por seed (mulberry32): mismo seed,
 * mismo path, en cualquier corrida. El estilo viene de dos pasadas con
 * desviaciones y rotaciones levemente distintas, como un marcador real.
 *
 * La forma base es una elipse deformada por:
 *   r(theta) = R * (1 + a1*sin(3*theta + f1) + a2*sin(5*theta + f2))  +  ruido
 * y se convierte a un path suave por splines Catmull-Rom -> bezier cúbica.
 *
 * API:
 *   C.Sketch.ellipsePath({cx, cy, rx, ry, seed, passes, wobble, points, rot})
 *       -> [{ d, rot, seed }]  (un path por pasada)
 *   C.Sketch.linePath({x1, y1, x2, y2, seed, passes, wobble})
 *       -> [{ d, rot, seed }]  (línea levemente curvada, para tachados)
 *   C.Sketch.catmull(points) -> "d" suave a partir de puntos [x,y]
 */
(function (root) {
  'use strict';

  var rngOf = root.CueLib && root.CueLib.Ease ? root.CueLib.Ease.wobble : null;
  if (!rngOf) throw new Error('[CueLib.Sketch] requiere engine/ease.js cargado antes');

  /** Catmull-Rom cerrado -> bezier cúbica. points: [[x,y], ...] */
  function catmullClosed(pts) {
    var n = pts.length;
    var d = 'M ' + pts[0][0].toFixed(2) + ' ' + pts[0][1].toFixed(2);
    for (var i = 0; i < n; i++) {
      var p0 = pts[(i - 1 + n) % n], p1 = pts[i], p2 = pts[(i + 1) % n], p3 = pts[(i + 2) % n];
      var c1x = p1[0] + (p2[0] - p0[0]) / 6, c1y = p1[1] + (p2[1] - p0[1]) / 6;
      var c2x = p2[0] - (p3[0] - p1[0]) / 6, c2y = p2[1] - (p3[1] - p1[1]) / 6;
      d += ' C ' + c1x.toFixed(2) + ' ' + c1y.toFixed(2) + ' ' +
                  c2x.toFixed(2) + ' ' + c2y.toFixed(2) + ' ' +
                  p2[0].toFixed(2) + ' ' + p2[1].toFixed(2);
    }
    return d + ' Z';
  }

  /** Catmull-Rom abierto -> bezier cúbica. */
  function catmullOpen(pts) {
    var n = pts.length;
    var d = 'M ' + pts[0][0].toFixed(2) + ' ' + pts[0][1].toFixed(2);
    for (var i = 0; i < n - 1; i++) {
      var p0 = pts[Math.max(0, i - 1)], p1 = pts[i], p2 = pts[i + 1], p3 = pts[Math.min(n - 1, i + 2)];
      var c1x = p1[0] + (p2[0] - p0[0]) / 6, c1y = p1[1] + (p2[1] - p0[1]) / 6;
      var c2x = p2[0] - (p3[0] - p1[0]) / 6, c2y = p2[1] - (p3[1] - p1[1]) / 6;
      d += ' C ' + c1x.toFixed(2) + ' ' + c1y.toFixed(2) + ' ' +
                  c2x.toFixed(2) + ' ' + c2y.toFixed(2) + ' ' +
                  p2[0].toFixed(2) + ' ' + p2[1].toFixed(2);
    }
    return d;
  }

  /**
   * Elipse "a mano": `passes` pasadas, cada una con seed distinto, rotación
   * propia y fase de wobble distinta. wobble es fracción del radio (0.03..0.06).
   */
  function ellipsePath(o) {
    var cx = o.cx, cy = o.cy, rx = o.rx, ry = o.ry;
    var seed = o.seed == null ? 7 : o.seed;
    var passes = o.passes == null ? 2 : o.passes;
    var wob = o.wobble == null ? 0.04 : o.wobble;
    var N = o.points == null ? 26 : o.points;
    var rot = o.rot == null ? -2 : o.rot; /* grados base de la primera pasada */
    var out = [];
    for (var k = 0; k < passes; k++) {
      var rng = rngOf(seed + k * 101);
      var ph1 = rng() * Math.PI * 2, ph2 = rng() * Math.PI * 2;
      var a1 = wob * (0.7 + rng() * 0.6), a2 = wob * (0.4 + rng() * 0.6);
      var pts = [];
      for (var i = 0; i < N; i++) {
        var th = (i / N) * Math.PI * 2;
        var r = 1 + a1 * Math.sin(3 * th + ph1) + a2 * Math.sin(5 * th + ph2) + (rng() - 0.5) * wob * 0.9;
        pts.push([cx + Math.cos(th) * rx * r, cy + Math.sin(th) * ry * r]);
      }
      out.push({ d: catmullClosed(pts), rot: rot + k * (2.2 + rng() * 2.5), seed: seed + k * 101 });
    }
    return out;
  }

  /**
   * Línea "a mano" para tachados/subrayados: leve arco + ruido de punto medio.
   * Devuelve una pasada por elemento del array.
   */
  function linePath(o) {
    var seed = o.seed == null ? 11 : o.seed;
    var passes = o.passes == null ? 1 : o.passes;
    var wob = o.wobble == null ? 0.5 : o.wobble; /* fracción del largo */
    var out = [];
    for (var k = 0; k < passes; k++) {
      var rng = rngOf(seed + k * 57);
      var dx = o.x2 - o.x1, dy = o.y2 - o.y1;
      var len = Math.sqrt(dx * dx + dy * dy) || 1;
      var nx = -dy / len, ny = dx / len; /* normal */
      var m1 = 0.33 + rng() * 0.15, m2 = 0.62 + rng() * 0.15;
      var w1 = (rng() - 0.5) * 2 * wob * len * 0.35;
      var w2 = (rng() - 0.5) * 2 * wob * len * 0.5;
      var pts = [
        [o.x1 + (rng() - 0.5) * wob * len * 0.1, o.y1 + (rng() - 0.5) * wob * len * 0.1],
        [o.x1 + dx * m1 + nx * w1, o.y1 + dy * m1 + ny * w1],
        [o.x1 + dx * m2 + nx * w2, o.y1 + dy * m2 + ny * w2],
        [o.x2 + (rng() - 0.5) * wob * len * 0.12, o.y2 + (rng() - 0.5) * wob * len * 0.12]
      ];
      out.push({ d: catmullOpen(pts), rot: 0, seed: seed + k * 57 });
    }
    return out;
  }

  root.CueLib.Sketch = { ellipsePath: ellipsePath, linePath: linePath, catmull: catmullClosed, catmullOpen: catmullOpen };
})(window);
