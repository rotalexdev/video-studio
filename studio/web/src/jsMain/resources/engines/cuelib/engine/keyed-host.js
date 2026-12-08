/**
 * keyed-host.js — CueLib host layer: chroma-key in canvas + layout presets.
 *
 * The host person video (.mp4) is delivered with its background already removed
 * upstream (green screen or pre-processed alpha). This module:
 *   1. loads the video into a <video> element (studio file picker or src),
 *   2. per frame, draws it into a canvas and removes the key color per pixel
 *      (YCbCr chroma distance + spill suppression),
 *   3. CueLib.attachHost(stage, host, layout) places the canvas into the first
 *      host card's hostMount (canvas fills the box), or directly into
 *      stage.layers.host with a layout preset.
 *
 * Determinism: seek(t) sets video.currentTime = t and redraws on 'seeked'.
 * Continuous playback preview uses the video clock; for the deterministic
 * render, stage HTML goes through html2video (frame-perfect seek) and the host
 * video is composited by scripts/composite_host.sh with the same chroma
 * parameters. The canvas key here is for preview/QA; ffmpeg is the export truth.
 *
 * Params:
 *   key         key color as '#RRGGBB' or {r,g,b} (default '#00B140', studio green;
 *               functional constant, not a themed color)
 *   similarity  0..1 chroma rejection radius (default 0.12; empirically on
 *               ffmpeg 7.1 chromakey the real scale is tight: ~0.10 is clean,
 *               0.30 keys out everything. Tune per footage in the studio.)
 *   spill       0..1 green spill suppression on kept pixels (default 0.15)
 *   fit         'cover' | 'contain' mapping of the video into the canvas box
 *   maxWidth    internal processing width cap (default 540, preview perf)
 *   video       optional HTMLVideoElement to adopt
 */
(function (root) {
  'use strict';

  var C = root.CueLib;
  var DEFAULT_KEY = '#00B140';

  function parseKey(color) {
    if (color && typeof color === 'object' && typeof color.r === 'number') {
      return { r: color.r, g: color.g, b: color.b };
    }
    var s = String(color || DEFAULT_KEY).replace('#', '');
    if (s.length !== 6) s = DEFAULT_KEY.replace('#', '');
    return {
      r: parseInt(s.slice(0, 2), 16),
      g: parseInt(s.slice(2, 4), 16),
      b: parseInt(s.slice(4, 6), 16)
    };
  }

  function KeyedHost(opts) {
    opts = opts || {};
    this.canvas = document.createElement('canvas');
    this.canvas.className = 'keyed-host-canvas';
    this.ctx = this.canvas.getContext('2d', { willReadFrequently: true });
    this.setKey(opts.key != null ? opts.key : DEFAULT_KEY);
    this.similarity = opts.similarity != null ? opts.similarity : 0.12;
    this.spill = opts.spill != null ? opts.spill : 0.15;
    this.fit = opts.fit === 'contain' ? 'contain' : 'cover';
    this.maxWidth = opts.maxWidth != null ? opts.maxWidth : 540;
    this.video = null;
    this._previewOn = false;

    var self = this;
    if (opts.video) this.setVideo(opts.video);
    this.canvas.addEventListener('seekedmarker', function () { self.draw(); });
  }

  KeyedHost.prototype.setKey = function (color) {
    this.key = parseKey(color);
    return this;
  };

  KeyedHost.prototype.setVideo = function (video) {
    this.video = video;
    if (video) {
      var self = this;
      video.addEventListener('seeked', function () { self.draw(); });
      video.addEventListener('loadeddata', function () { self.draw(); });
    }
    return this;
  };

  /** Load a File/Blob (studio picker) or a URL string. */
  KeyedHost.prototype.load = function (src) {
    var self = this;
    if (typeof src === 'string') {
      var v = document.createElement('video');
      v.muted = true;
      v.playsInline = true;
      v.preload = 'auto';
      v.src = src;
      this.setVideo(v);
      return v;
    }
    var url = URL.createObjectURL(src);
    var v2 = document.createElement('video');
    v2.muted = true;
    v2.playsInline = true;
    v2.preload = 'auto';
    v2.src = url;
    this.setVideo(v2);
    return v2;
  };

  /** Size the internal buffer to the canvas box aspect, capped by maxWidth. */
  KeyedHost.prototype._syncSize = function () {
    var rect = this.canvas.getBoundingClientRect();
    var bw = Math.max(1, Math.round(rect.width || this.maxWidth));
    var bh = Math.max(1, Math.round(rect.height || this.maxWidth * 16 / 9));
    var boxAspect = bw / bh;
    var w, h;
    if (boxAspect >= 1) { w = this.maxWidth; h = Math.max(1, Math.round(this.maxWidth / boxAspect)); }
    else { h = this.maxWidth * 2; w = Math.max(1, Math.round(this.maxWidth * 2 * boxAspect)); }
    if (this.canvas.width !== w || this.canvas.height !== h) {
      this.canvas.width = w;
      this.canvas.height = h;
    }
  };

  /** Draw + chroma-key the current video frame. Absolute function of video time. */
  KeyedHost.prototype.draw = function () {
    var v = this.video;
    if (!v || !v.videoWidth) return false;
    this._syncSize();
    var w = this.canvas.width, h = this.canvas.height;

    /* map video into canvas box (cover/contain) */
    var va = v.videoWidth / v.videoHeight;
    var ba = w / h;
    var dw, dh;
    if ((this.fit === 'cover') === (va > ba)) { /* cover: scale to larger; contain: to smaller */
      dh = this.fit === 'cover' ? h : w / va;
      dw = this.fit === 'cover' ? h * va : w;
    } else {
      dw = this.fit === 'cover' ? w : h * va;
      dh = this.fit === 'cover' ? w / va : h;
    }
    var dx = (w - dw) / 2, dy = (h - dh) / 2;

    this.ctx.clearRect(0, 0, w, h);
    this.ctx.drawImage(v, dx, dy, dw, dh);

    var img = this.ctx.getImageData(0, 0, w, h);
    var d = img.data;
    var k = this.key;
    var kcb = -0.168736 * k.r - 0.331264 * k.g + 0.5 * k.b + 128;
    var kcr = 0.5 * k.r - 0.418688 * k.g - 0.081312 * k.b + 128;
    var t0 = this.similarity * 120;
    var t1 = t0 + 40;
    var spill = this.spill;

    for (var i = 0; i < d.length; i += 4) {
      var r = d[i], g = d[i + 1], b = d[i + 2];
      var cb = -0.168736 * r - 0.331264 * g + 0.5 * b + 128;
      var cr = 0.5 * r - 0.418688 * g - 0.081312 * b + 128;
      var dd = Math.sqrt((cb - kcb) * (cb - kcb) + (cr - kcr) * (cr - kcr));
      var alpha;
      if (dd < t0) alpha = 0;
      else if (dd > t1) alpha = 255;
      else alpha = Math.round(255 * (dd - t0) / (t1 - t0));
      if (alpha === 0) { d[i + 3] = 0; continue; }
      if (spill > 0) {
        var mid = (r + b) / 2;
        if (g > mid) d[i + 1] = Math.round(g - (g - mid) * spill);
      }
      d[i + 3] = alpha;
    }
    this.ctx.putImageData(img, 0, 0);
    return true;
  };

  /** Deterministic seek: park the video at t and redraw on 'seeked'. */
  KeyedHost.prototype.seek = function (t) {
    var v = this.video;
    if (!v) return t;
    var self = this;
    var done = function () { v.removeEventListener('seeked', done); self.draw(); };
    v.addEventListener('seeked', done);
    v.currentTime = Math.max(0, Number(t) || 0);
    return t;
  };

  /** Continuous preview loop (video clock). Stop with stopPreview(). */
  KeyedHost.prototype.startPreview = function () {
    var self = this;
    this._previewOn = true;
    (function loop() {
      if (!self._previewOn) return;
      self.draw();
      requestAnimationFrame(loop);
    })();
  };

  KeyedHost.prototype.stopPreview = function () { this._previewOn = false; };

  /** Layout presets for direct attachment to stage.layers.host (no host card). */
  var LAYOUTS = {
    'lower-third-left': function (s) {
      s.width = '62%'; s.left = '3%'; s.right = 'auto'; s.bottom = '3%'; s.top = 'auto';
      s.height = 'auto'; s.borderRadius = '0'; s.transform = 'none';
    },
    'lower-third-right': function (s) {
      s.width = '62%'; s.left = 'auto'; s.right = '3%'; s.bottom = '3%'; s.top = 'auto';
      s.height = 'auto'; s.borderRadius = '0'; s.transform = 'none';
    },
    'side-left': function (s) {
      s.width = '44%'; s.left = '3%'; s.right = 'auto'; s.top = '50%'; s.bottom = 'auto';
      s.height = 'auto'; s.borderRadius = '0'; s.transform = 'translateY(-50%)';
    },
    'side-right': function (s) {
      s.width = '44%'; s.left = 'auto'; s.right = '3%'; s.top = '50%'; s.bottom = 'auto';
      s.height = 'auto'; s.borderRadius = '0'; s.transform = 'translateY(-50%)';
    },
    'corner-bubble': function (s) {
      s.width = '32%'; s.left = 'auto'; s.right = '3%'; s.bottom = '3%'; s.top = 'auto';
      s.height = 'auto'; s.borderRadius = '16cqw'; s.transform = 'none';
    },
    'full-frame': function (s) {
      s.width = '100%'; s.height = '100%'; s.left = '0'; s.right = 'auto';
      s.top = '0'; s.bottom = 'auto'; s.borderRadius = '0'; s.transform = 'none';
    }
  };

  KeyedHost.prototype.applyLayout = function (name) {
    var fn = LAYOUTS[name] || LAYOUTS['full-frame'];
    fn(this.canvas.style);
    this.layout = name;
    return this;
  };

  KeyedHost.LAYOUTS = Object.keys(LAYOUTS);

  C.KeyedHost = KeyedHost;
})(window);
