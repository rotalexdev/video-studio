/**
 * camera/slow-push — Cámara determinista sobre todo el stage (Ken Burns).
 *
 * This card drives the stage CAMERA PLANE (.cue-camera, a wrapper around all
 * layers): stage.setCamera({ scale, x, y }) writes an ABSOLUTE transform.
 * The engine resets the camera to identity at the start of every seek pass,
 * so when this cue leaves its window the stage reverts cleanly — no leftovers.
 *
 * Motion: scale interpolates from -> to with the chosen easing (default M3
 * emphasized), starting at pushAt over pushDur seconds, then holds. Pan
 * (percent of the stage box) is CLAMPED to (scale-1)*50 per axis: at scale s
 * the scaled content extends (s-1)/2 of the stage on each side, so staying
 * inside that bound guarantees no edge ever uncovers the root background.
 *
 * Add the cue FIRST (any order works — the transform is absolute — but first
 * reads clearly) and let every other card run under the push. Stack a second
 * camera cue later in the timeline for a multi-move piece; avoid overlaps.
 *
 * The el is inert (the engine does not mount camera cards into a layer).
 */
(function (C) {
  'use strict';
  C.register({
    id: 'camera/slow-push',
    title: 'Slow Push',
    category: 'camera',
    layer: 'camera',
    intent: 'Deterministic Ken Burns push over the whole stage: absolute scale + pan on the camera plane, edge-safe by construction.',
    params: {
      from: { type: 'number', default: 1.0, min: 1 },
      to: { type: 'number', default: 1.12, min: 1 },
      pushAt: { type: 'number', default: 0.3, min: 0 },
      pushDur: { type: 'number', default: 2.6, min: 0.2 },
      panX: { type: 'number', default: 0, min: -6, max: 6 },
      panY: { type: 'number', default: 0, min: -6, max: 6 },
      ease: { type: 'string', default: 'emphasized', enum: ['emphasized', 'standard', 'linear', 'inOut'] }
    },
    mount: function (stage, p) {
      var u = C.util, E = C.Ease;
      var el = document.createElement('div'); /* inert: lives outside layers */

      var easeFn = p.ease === 'linear' ? E.linear
        : p.ease === 'inOut' ? E.cubicInOut
        : p.ease === 'standard' ? E.standard
        : E.emphasized;

      function paint(t) {
        var k = easeFn(E.seg(t, p.pushAt, p.pushDur));
        var scale = p.from + (p.to - p.from) * k;
        var maxX = (scale - 1) * 50;
        var maxY = (scale - 1) * 50;
        var x = u.clamp(p.panX * k, -maxX, maxX);
        var y = u.clamp(p.panY * k, -maxY, maxY);
        stage.setCamera({ scale: scale, x: x, y: y });
      }
      return { el: el, seek: paint };
    }
  });
})(window.CueLib);
