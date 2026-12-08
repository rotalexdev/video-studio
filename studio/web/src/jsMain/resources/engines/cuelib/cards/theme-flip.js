/**
 * transition/theme-flip — Transición de ESQUEMA claro/oscuro M3.
 *
 * Ocasión narrativa: el corte de acto. Cambiar el esquema completo de la
 * cuenta (claro <-> oscuro) es el gesto M3 más brutal que existe como
 * transición: todos los tokens del stage se intercambian de golpe bajo la
 * cobertura, y el mundo nuevo se revela. Sin un solo hex: el overlay lee el
 * esquema DESTINO porque la card setea data-theme en su propio subárbol
 * (los custom properties de tokens.css están declarados por selector
 * [data-theme="dark"], y la cascada hace el resto).
 *
 * Mecánica determinista (función pura de t, reversible):
 *   1. Wipe in: un panel de surface-container-lowest del esquema DESTINO
 *      barre de abajo hacia arriba con clip-path inset + emphasized
 *      (dos segmentos). La palabra aterriza bajo la cobertura.
 *   2. Cobertura total (t >= coverT): el atributo data-theme del stage
 *      pasa al esquema destino. Como está tapado, el intercambio de todos
 *      los tokens es invisible. En reversa (t < coverT) el atributo vuelve
 *      al esquema original: la card es pura función de t.
 *   3. Hold: palabra con spring snap + tracking que se cierra.
 *   4. Wipe out: el mismo panel se retira hacia arriba con emphasized y
 *      revela el stage YA convertido. En reproducción hacia adelante el
 *      esquema persiste (así se usa en un video real: acto 2 en oscuro).
 *
 * Params: scheme = 'dark' | 'light' (destino). El esquema inicial se lee
 * del stage en el mount.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'transition/theme-flip',
    title: 'Theme Flip',
    category: 'transition',
    layer: 'transition',
    intent: 'Flip the whole account scheme light<->dark behind a full-cover wipe; the new act starts re-themed.',
    requires: ['m3kit'],
    params: {
      scheme: { type: 'string', default: 'dark' },
      word: { type: 'string', default: 'ACTO 2' },
      sub: { type: 'string', default: '' },
      inDur: { type: 'number', default: 0.5 },
      outDur: { type: 'number', default: 0.5 },
      size: { type: 'number', default: 0 }
    },
    mount: function (stage, p) {
      if (!window.M3Kit) throw new Error('[theme-flip] requiere m3kit (m3/vendor/mcu.iife.js + m3/m3kit.js)');
      var u = C.util, E = C.Ease, T = C.Text;
      var target = String(p.scheme).toLowerCase() === 'light' ? 'light' : 'dark';
      var initial = stage.root.getAttribute('data-theme') || 'light';

      var el = document.createElement('div');
      u.fill(el);

      /* Panel del esquema DESTINO: su propio data-theme hace que cada
         var(--md-sys-color-*) dentro resuelva al esquema nuevo. */
      var panel = document.createElement('div');
      panel.setAttribute('data-theme', target);
      u.fill(panel);
      panel.style.background = 'var(--md-sys-color-surface-container-lowest)';
      el.appendChild(panel);

      /* Bloque tipográfico del hold. */
      var block = document.createElement('div');
      block.style.position = 'absolute';
      block.style.inset = '0';
      block.style.display = 'flex';
      block.style.flexDirection = 'column';
      block.style.alignItems = 'center';
      block.style.justifyContent = 'center';
      block.style.gap = '2.2cqh';
      block.style.opacity = '0';
      panel.appendChild(block);

      var word = document.createElement('div');
      word.style.fontFamily = 'var(--cl-font-display)';
      var len = Math.max(3, String(p.word).replace(/\s+/g, '').length);
      var fs = p.size > 0 ? p.size : Math.min(26, 94 / (0.58 * len));
      word.style.fontSize = fs.toFixed(2) + 'cqw';
      word.style.lineHeight = '1.05';
      word.style.color = 'var(--md-sys-color-on-surface)';
      word.style.textTransform = 'uppercase';
      word.style.textAlign = 'center';
      block.appendChild(word);
      var chars = T.splitChars(word, String(p.word).toUpperCase());

      if (p.sub) {
        var sub = document.createElement('div');
        sub.style.font = 'var(--md-sys-typescale-body-large)';
        sub.style.letterSpacing = 'var(--md-sys-typescale-body-large-letter-spacing)';
        sub.style.color = 'var(--md-sys-color-on-surface-variant)';
        sub.textContent = p.sub;
        sub.style.opacity = '0';
        block.appendChild(sub);
        var subEl = sub;
      }

      var tOutAt = Infinity;
      function outStart() { return tOutAt === Infinity ? Infinity : tOutAt - p.outDur; }

      function paint(t) {
        /* --- 1) wipe in: cobertura de abajo hacia arriba (inset bottom). --- */
        var ink = E.emphasized(E.seg(t, 0.02, p.inDur));
        var covering = 100 * ink;
        panel.style.clipPath = 'inset(0 0 ' + (100 - covering).toFixed(3) + '% 0)';

        /* --- 2) intercambio de esquema: SOLO cubierto. Puro en t. --- */
        if (t >= p.inDur) stage.root.setAttribute('data-theme', target);
        else stage.root.setAttribute('data-theme', initial);

        /* --- 3) hold: palabra + tracking. --- */
        var hold = t >= p.inDur;
        var sk = E.spring('snap', E.seg(t, p.inDur + 0.05, 0.6));
        block.style.opacity = hold ? '1' : '0';
        var track = (1 - u.clamp(sk, 0, 1)) * 0.08;
        word.style.letterSpacing = track.toFixed(3) + 'em';
        for (var i = 0; i < chars.length; i++) {
          var ck = E.expoOut(E.seg(t, p.inDur + 0.05 + i * 0.028, 0.4));
          chars[i].el.style.opacity = String(u.clamp(ck * 1.4, 0, 1));
          chars[i].el.style.transform = 'translateY(' + ((1 - ck) * 0.9).toFixed(3) + 'em)';
        }
        if (typeof subEl !== 'undefined') {
          var sbk = E.emphDecel(E.seg(t, p.inDur + 0.45, 0.4));
          subEl.style.opacity = sbk.toFixed(3);
          subEl.style.transform = 'translateY(' + ((1 - sbk) * 0.6).toFixed(3) + 'em)';
        }

        /* --- 4) wipe out: el panel se retira hacia arriba (inset top). --- */
        var os = outStart();
        if (t >= os) {
          var ok = E.emphasized(E.seg(t, os, p.outDur));
          panel.style.clipPath = 'inset(' + (100 * ok).toFixed(3) + '% 0 0 0)';
          block.style.opacity = String(u.clamp(1 - ok * 1.6, 0, 1));
        }
      }
      return {
        el: el,
        seek: paint,
        setTimeWindow: function (tIn, tOut) { tOutAt = tOut; }
      };
    }
  });
})(window.CueLib);
