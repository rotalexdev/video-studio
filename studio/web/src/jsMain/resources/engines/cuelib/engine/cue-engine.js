/**
 * cue-engine.js — CueLib deterministic stage engine.
 *
 * A stage is a set of stacked layers (bg, content, data, emphasis, host, text,
 * transition). Cue cards mount into the layer declared by their definition and
 * stay hidden until their time window [tIn, tOut). Every visual state is an
 * absolute function of the seek time `t`: NO CSS animations, NO transitions,
 * NO requestAnimationFrame inside cards. Rendering is frame-exact and
 * exportable to MP4 through a deterministic seek(t) driver.
 *
 * Contract (classic scripts only — demos open via file://, ES modules fail on CORS):
 *
 *   (function (C) {
 *     C.register({
 *       id: 'data/counter-roll',
 *       title: 'Counter Roll',
 *       category: 'data',            // emphasis | data | narrative | text | host | transition
 *       layer: 'data',               // bg | content | data | emphasis | host | text | transition
 *       intent: 'Roll a number while the VO mentions it',
 *       params: { value: { type: 'number', default: 73 }, suffix: { type: 'string', default: '%' } },
 *       mount(stage, p) {
 *         // Build DOM inside stage.layers[<layer>]. Colors: ONLY var(--md-sys-color-*), zero hex.
 *         return { el, seek(t) { /* absolute state at local time t *\/ }, hostMount? };
 *       }
 *     });
 *   })(window.CueLib);
 *
 * Host cards return an extra `hostMount` element: keyed-host.js attaches the
 * keyed video canvas there (the .mp4 with the background already removed).
 *
 * Scaling: the stage root is a size container (container-type: size); cards use
 * cqw/cqh units so typography and spacing scale with the stage box.
 *
 * Colors: cards must read Material Design 3 tokens only
 * (var(--md-sys-color-*)) after the host page imports the account tokens.css.
 * The sample pack lives at assets/sample-tokens.css (mentalidad_feroz).
 */
(function (root) {
  'use strict';

  var VERSION = '0.2.0';

  /** Layer order, bottom to top. */
  var LAYERS = ['bg', 'content', 'data', 'emphasis', 'host', 'text', 'transition'];
  var Z = { bg: 1, content: 2, data: 3, emphasis: 4, host: 5, text: 6, transition: 7 };

  var registry = {};

  function makeEl(tag, cls) {
    var e = document.createElement(tag);
    if (cls) e.className = cls;
    return e;
  }

  var util = {
    /** Make an element fill its layer (absolute, full-bleed). */
    fill: function (el) {
      el.style.position = 'absolute';
      el.style.inset = '0';
      return el;
    },
    clamp: function (v, a, b) { return Math.min(b, Math.max(a, v)); },
    ease: {
      linear: function (t) { return t; },
      outCubic: function (t) { t = util.clamp(t, 0, 1); return 1 - Math.pow(1 - t, 3); },
      inCubic: function (t) { t = util.clamp(t, 0, 1); return t * t * t; },
      inOutCubic: function (t) {
        t = util.clamp(t, 0, 1);
        return t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
      },
      outBack: function (t) {
        t = util.clamp(t, 0, 1);
        var c1 = 1.70158, c3 = c1 + 1;
        return 1 + c3 * Math.pow(t - 1, 3) + c1 * Math.pow(t - 1, 2);
      },
      /** Symmetric smooth 0->1->0 envelope across [0,1]. */
      envelope: function (t) { t = util.clamp(t, 0, 1); return Math.sin(Math.PI * t); }
    },
    /** Format a number for display (es-AR, fixed decimals). Deterministic in V8. */
    fmt: function (n, decimals) {
      var d = decimals || 0;
      return Number(n).toLocaleString('es-AR', { minimumFractionDigits: d, maximumFractionDigits: d });
    },
    /** Smoothstep ramp between edge0 and edge1. */
    smooth: function (t, edge0, edge1) {
      var x = util.clamp((t - edge0) / (edge1 - edge0), 0, 1);
      return x * x * (3 - 2 * x);
    }
  };

  function CueStage(opts) {
    opts = opts || {};
    this.opts = opts;
    this.aspect = opts.aspect || '9:16';
    this.cues = [];
    this._seq = 0;
    /** Elements exposed by host cards: [{ cue, el }]. */
    this.hostMounts = [];

    var stage = this;
    var root = makeEl('div', 'cue-stage');
    root.style.position = 'relative';
    root.style.overflow = 'hidden';
    root.style.width = '100%';
    root.style.height = '100%';
    root.style.background = 'var(--md-sys-color-surface)';
    root.style.containerType = 'size';
    root.style.fontSize = '0'; /* inline-block whitespace guard */
    this.root = root;

    this.layers = {};
    /* Camera plane: every layer lives inside it. Camera cues (category
       'camera') write an absolute transform via stage.setCamera(); seek()
       resets it to identity at the start of every pass, so a camera cue that
       leaves its window reverts cleanly. */
    var camera = makeEl('div', 'cue-camera');
    camera.style.position = 'absolute';
    camera.style.inset = '0';
    camera.style.willChange = 'transform';
    root.appendChild(camera);
    this.camera = camera;
    LAYERS.forEach(function (name) {
      var layer = makeEl('div', 'cue-layer cue-layer-' + name);
      layer.style.position = 'absolute';
      layer.style.inset = '0';
      layer.style.zIndex = String(Z[name]);
      layer.style.pointerEvents = 'none';
      layer.style.overflow = 'hidden';
      camera.appendChild(layer);
      stage.layers[name] = layer;
    });

    if (opts.container) opts.container.appendChild(root);
  }

  /**
   * cfg: { card: '<registry id>', tIn: number, tOut: number, params?: object, id?: string }
   * Mounts the card into its declared layer and returns the cue handle.
   */
  CueStage.prototype.addCue = function (cfg) {
    if (!cfg || typeof cfg.card !== 'string') {
      throw new Error('[CueLib] addCue requires cfg.card');
    }
    var def = registry[cfg.card];
    if (!def) throw new Error('[CueLib] unknown card: "' + cfg.card + '"');

    /* Apply schema defaults, then overlay caller params (single source of truth). */
    var params = {};
    Object.keys(def.params).forEach(function (k) {
      var d = def.params[k];
      params[k] = (d && d.default !== undefined) ? d.default : undefined;
    });
    if (cfg.params) {
      Object.keys(cfg.params).forEach(function (k) { params[k] = cfg.params[k]; });
    }

    var inst = def.mount(this, params);
    if (!inst || !inst.el) throw new Error('[CueLib] card "' + def.id + '" must return { el, seek }');

    /* Camera cards drive stage.setCamera() from seek(); their el is inert. */
    if (def.layer !== 'camera') {
      var layer = this.layers[def.layer] || this.layers.content;
      layer.appendChild(inst.el);
    }

    var cue = {
      id: cfg.id || (cfg.card.replace(/[^a-z0-9]+/gi, '-') + '-' + (++this._seq)),
      card: def.id,
      def: def,
      tIn: Number(cfg.tIn) || 0,
      tOut: (cfg.tOut == null || isNaN(Number(cfg.tOut))) ? Infinity : Number(cfg.tOut),
      params: params,
      inst: inst,
      el: inst.el
    };
    inst.el.style.visibility = 'hidden';

    /* Protocolo opcional: la card puede conocer su ventana para calcular
       entradas/salidas contra el tOut real (exits limpios sin params extra). */
    if (typeof inst.setTimeWindow === 'function') {
      inst.setTimeWindow(cue.tIn, cue.tOut);
    }

    if (inst.hostMount) this.hostMounts.push({ cue: cue, el: inst.hostMount });
    this.cues.push(cue);
    return cue;
  };

  CueStage.prototype.removeCue = function (idOrCue) {
    var id = typeof idOrCue === 'string' ? idOrCue : idOrCue.id;
    for (var i = 0; i < this.cues.length; i++) {
      if (this.cues[i].id === id) {
        this.cues[i].el.remove();
        for (var j = 0; j < this.hostMounts.length; j++) {
          if (this.hostMounts[j].cue.id === id) this.hostMounts.splice(j, 1);
        }
        this.cues.splice(i, 1);
        return true;
      }
    }
    return false;
  };

  CueStage.prototype.clear = function () {
    while (this.cues.length) this.removeCue(this.cues[0].id);
  };

  /**
   * Absolute camera state: scale + pan in percent of the stage box. Written
   * by camera cards inside seek(); pan should stay within (scale-1)*50 % per
   * axis so scaled layers never uncover the root edge.
   */
  CueStage.prototype.setCamera = function (state) {
    var s = state || {};
    var sc = Number(s.scale) || 1;
    var x = Number(s.x) || 0;
    var y = Number(s.y) || 0;
    this.camera.style.transform =
      'translate(' + x.toFixed(4) + '%, ' + y.toFixed(4) + '%) scale(' + sc.toFixed(6) + ')';
  };

  /** Absolute, deterministic state for time t (seconds). */
  CueStage.prototype.seek = function (t) {
    t = Number(t) || 0;
    this.setCamera(null);
    for (var i = 0; i < this.cues.length; i++) {
      var c = this.cues[i];
      var on = t >= c.tIn && t < c.tOut;
      if (on) {
        c.el.style.visibility = 'visible';
        if (typeof c.inst.seek === 'function') c.inst.seek(t - c.tIn);
      } else {
        c.el.style.visibility = 'hidden';
      }
    }
    return t;
  };

  CueStage.prototype.duration = function () {
    var d = 0;
    for (var i = 0; i < this.cues.length; i++) {
      if (isFinite(this.cues[i].tOut)) d = Math.max(d, this.cues[i].tOut);
    }
    return d;
  };

  CueStage.prototype.cuesAt = function (t) {
    var out = [];
    for (var i = 0; i < this.cues.length; i++) {
      var c = this.cues[i];
      if (t >= c.tIn && t < c.tOut) out.push(c);
    }
    return out;
  };

  var CueLib = {
    version: VERSION,
    layers: LAYERS,
    categories: ['emphasis', 'data', 'narrative', 'text', 'host', 'transition', 'camera'],
    registry: registry,
    util: util,
    register: function (def) {
      if (!def || typeof def.id !== 'string') throw new Error('[CueLib] card def requires a string id');
      if (typeof def.mount !== 'function') throw new Error('[CueLib] card "' + def.id + '" requires mount()');
      def.category = def.category || def.id.split('/')[0];
      def.layer = def.layer || 'content';
      def.title = def.title || def.id;
      def.intent = def.intent || '';
      def.params = def.params || {};
      registry[def.id] = def;
      return def;
    },
    get: function (id) { return registry[id] || null; },
    list: function () {
      return Object.keys(registry).sort().map(function (k) { return registry[k]; });
    },
    createStage: function (opts) { return new CueStage(opts); },

    /**
     * Attach a KeyedHost canvas to the stage.
     * Preference: first host card hostMount (canvas fills that box);
     * fallback: stage.layers.host with a layout preset.
     * Layouts: lower-third-left | lower-third-right | side-left | side-right
     *          | corner-bubble | full-frame
     */
    attachHost: function (stage, host, layout) {
      var first = stage.hostMounts[0];
      var target = first ? first.el : stage.layers.host;
      target.appendChild(host.canvas);
      host.canvas.style.position = 'absolute';
      if (first) {
        host.canvas.style.inset = '0';
        host.canvas.style.width = '100%';
        host.canvas.style.height = '100%';
      } else {
        host.applyLayout(layout || 'full-frame');
      }
      return target;
    }
  };

  root.CueLib = CueLib;
})(window);
