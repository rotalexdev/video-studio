/**
 * host/corner-bubble — Presencia en burbuja circular en una esquina.
 *
 * La persona (video con fondo ya removido, montado por keyed-host.js en el
 * hostMount) vive en un disco con borde primary y sombra suave, en la
 * esquina que se pida. Entrada con resorte `pop` + un anillo que se expande
 * y se disuelve (0.7s, expo.out) como pulso de llegada. Después la burbuja
 * FLOTA (seno ±0.5cqh, período 3.4s) para no quedar congelada, y un chip de
 * identidad (primary-container) entra debajo.
 *
 * Sin video, el disco muestra las iniciales detrás del hostMount (queda a
 * propósito: señaliza dónde se engancha el canvas).
 */
(function (C) {
  'use strict';
  C.register({
    id: 'host/corner-bubble',
    title: 'Corner Bubble',
    category: 'host',
    layer: 'host',
    intent: 'Keep the person present in a circular brand-ringed bubble at a corner, floating gently, with an identity chip.',
    params: {
      name: { type: 'string', default: 'ALEX' },
      role: { type: 'string', default: 'Mentalidad Feroz' },
      corner: { type: 'string', default: 'br', enum: ['br', 'bl', 'tr', 'tl'] },
      size: { type: 'number', default: 0.34, min: 0.18, max: 0.6 },
      margin: { type: 'number', default: 4, min: 1, max: 10 },
      popAt: { type: 'number', default: 0.15, min: 0 },
      float: { type: 'boolean', default: true },
      chip: { type: 'boolean', default: true }
    },
    mount: function (stage, p) {
      var u = C.util, E = C.Ease;
      var el = document.createElement('div');
      u.fill(el);

      var anchor = document.createElement('div');
      anchor.style.position = 'absolute';
      anchor.style.width = (p.size * 100) + 'cqw';
      var top = p.corner.charAt(0) === 't';
      var left = p.corner.charAt(1) === 'l';
      anchor.style[top ? 'top' : 'bottom'] = p.margin + 'cqh';
      anchor.style[left ? 'left' : 'right'] = p.margin + 'cqw';
      el.appendChild(anchor);

      /* Burbuja. */
      var bubble = document.createElement('div');
      bubble.style.position = 'relative';
      bubble.style.width = '100%';
      bubble.style.aspectRatio = '1 / 1';
      bubble.style.borderRadius = '50%';
      bubble.style.overflow = 'hidden';
      bubble.style.border = '0.7cqw solid var(--md-sys-color-primary)';
      bubble.style.background = 'var(--md-sys-color-surface-container-lowest)';
      bubble.style.boxShadow = '0 1.2cqh 3cqw color-mix(in oklab, var(--md-sys-color-shadow) 35%, transparent)';
      bubble.style.opacity = '0';
      anchor.appendChild(bubble);

      /* Iniciales de fondo (visibles sin video). */
      var initials = document.createElement('div');
      u.fill(initials);
      initials.style.display = 'flex';
      initials.style.alignItems = 'center';
      initials.style.justifyContent = 'center';
      initials.style.fontFamily = 'var(--cl-font-display)';
      initials.style.fontSize = (p.size * 42) + 'cqw';
      initials.style.color = 'color-mix(in oklab, var(--md-sys-color-on-surface-variant) 40%, transparent)';
      initials.textContent = String(p.name || '?').trim().charAt(0).toUpperCase();
      bubble.appendChild(initials);

      /* hostMount: el canvas del video keyed llena la burbuja. */
      var hostMount = document.createElement('div');
      u.fill(hostMount);
      hostMount.style.overflow = 'hidden';
      hostMount.style.borderRadius = '50%';
      bubble.appendChild(hostMount);

      /* Anillo de llegada. */
      var ring = document.createElement('div');
      ring.style.position = 'absolute';
      ring.style.inset = '-0.7cqw';
      ring.style.borderRadius = '50%';
      ring.style.border = '0.35cqw solid var(--md-sys-color-primary)';
      ring.style.opacity = '0';
      anchor.appendChild(ring);

      /* Chip de identidad. */
      var chipEl = null;
      if (p.chip) {
        chipEl = document.createElement('div');
        chipEl.style.position = 'absolute';
        chipEl.style.top = '100%';
        chipEl.style.marginTop = '1.4cqh';
        chipEl.style.left = left ? '0' : 'auto';
        chipEl.style.right = left ? 'auto' : '0';
        chipEl.style.display = 'inline-flex';
        chipEl.style.alignItems = 'center';
        chipEl.style.gap = '1.6cqw';
        chipEl.style.background = 'var(--md-sys-color-primary-container)';
        chipEl.style.color = 'var(--md-sys-color-on-primary-container)';
        chipEl.style.borderRadius = '999px';
        chipEl.style.padding = '1.6cqw 2.8cqw';
        chipEl.style.whiteSpace = 'nowrap';
        chipEl.style.opacity = '0';
        var nm = document.createElement('span');
        nm.style.fontFamily = 'var(--cl-font-body)';
        nm.style.fontSize = '3.1cqw';
        nm.style.fontWeight = '800';
        nm.textContent = p.name;
        var rl = document.createElement('span');
        rl.style.fontFamily = 'var(--cl-font-body)';
        rl.style.fontSize = '2.5cqw';
        rl.style.fontWeight = '600';
        rl.style.opacity = '0.75';
        rl.textContent = p.role;
        chipEl.appendChild(nm);
        chipEl.appendChild(rl);
        anchor.appendChild(chipEl);
      }

      var tOutAt = Infinity;

      function paint(t) {
        /* Entrada pop + anillo. */
        var s = Math.min(1.12, E.spring('pop', t - p.popAt));
        var inK = u.clamp(E.quadOut(E.seg(t, p.popAt, 0.16)), 0, 1);
        var exitK = tOutAt === Infinity ? 0 : E.emphAccel(E.seg(t, tOutAt - 0.3, 0.3));
        var vis = inK * (1 - exitK);

        bubble.style.opacity = String(vis);
        bubble.style.transform = 'scale(' + (0.55 + 0.45 * s * (1 - exitK * 0.3)).toFixed(4) + ')';

        var rk = E.expoOut(E.seg(t, p.popAt + 0.1, 0.7));
        ring.style.opacity = String(u.clamp(0.6 * (1 - rk) * vis, 0, 0.6));
        ring.style.transform = 'scale(' + (0.9 + rk * 0.4).toFixed(4) + ')';

        /* Flote: seno puro, amplitud mínima. */
        if (p.float) {
          anchor.style.transform = 'translateY(' + (Math.sin(2 * Math.PI * t / 3.4) * 0.5).toFixed(3) + 'cqh)';
        }

        if (chipEl) {
          var ck = E.emphDecel(E.seg(t, p.popAt + 0.3, 0.35));
          chipEl.style.opacity = (ck * vis).toFixed(3);
          chipEl.style.transform = 'translateY(' + ((1 - ck) * 0.6).toFixed(3) + 'em)';
        }
      }
      return { el: el, seek: paint, hostMount: hostMount };
    }
  });
})(window.CueLib);
