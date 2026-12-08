/**
 * host/follow-cta — CTA de cierre: presencia, handle y botón que se llena.
 *
 * Structure:
 *   - Avatar disc with a circular hostMount: with a keyed video attached, the
 *     person lives INSIDE the disc (CueLib.attachHost fills the first
 *     hostMount); without video, the initials show through.
 *   - Handle + note, then a pill button. At fillAt a primary layer sweeps in
 *     via clip-path (inset right -> 0) with emphasized-decelerate; the base
 *     label sits UNDER the fill (no crossfade needed — the sweep covers it),
 *     and the filled label carries the done-state + a drawn check.
 *   - CONFETTI, deterministic physics: each particle is a closed-form
 *     projectile  x(t) = x0 + vx*t,  y(t) = y0 + vy*t + g*t^2/2  with seeded
 *     launch angle (-90deg +/- 65deg fan), speed, spin and size (mulberry32).
 *     Fade starts at the apex (vy + g*t = 0), so every particle dies exactly
 *     at the top of its arc. Colors cycle primary/tertiary/secondary.
 *
 * M3 semantics: secondary-container = resting action, primary = committed,
 * tertiary/secondary confetti accents. Zero hex.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'host/follow-cta',
    title: 'Follow CTA',
    category: 'host',
    layer: 'host',
    intent: 'Close the video: presence in a circular bubble, the handle, and a follow button that fills with a sweep and bursts confetti.',
    params: {
      handle: { type: 'string', default: '@mentalidad.feroz' },
      name: { type: 'string', default: 'ALEX' },
      label: { type: 'string', default: 'SEGUIR' },
      doneLabel: { type: 'string', default: 'SEGUIDO' },
      note: { type: 'string', default: 'un video por dia. sin excusas.' },
      popAt: { type: 'number', default: 0.15, min: 0 },
      fillAt: { type: 'number', default: 1.5, min: 0.2 },
      fillDur: { type: 'number', default: 0.42, min: 0.15 },
      confetti: { type: 'boolean', default: true },
      size: { type: 'number', default: 26, min: 16, max: 40 }
    },
    mount: function (stage, p) {
      var u = C.util, E = C.Ease;
      var el = document.createElement('div');
      u.fill(el);
      el.style.display = 'flex';
      el.style.flexDirection = 'column';
      el.style.alignItems = 'center';
      el.style.justifyContent = 'flex-end';
      el.style.paddingBottom = '13cqh';
      el.style.gap = '1.9cqh';
      el.style.opacity = '0';

      /* Avatar disc + circular hostMount. */
      var disc = document.createElement('div');
      disc.style.position = 'relative';
      disc.style.width = p.size + 'cqw';
      disc.style.height = p.size + 'cqw';
      disc.style.opacity = '0';

      var initials = document.createElement('div');
      u.fill(initials);
      initials.style.borderRadius = '50%';
      initials.style.background = 'var(--md-sys-color-primary)';
      initials.style.display = 'flex';
      initials.style.alignItems = 'center';
      initials.style.justifyContent = 'center';
      initials.style.fontFamily = 'var(--cl-font-display)';
      initials.style.fontSize = (p.size * 0.3).toFixed(2) + 'cqw';
      initials.style.color = 'var(--md-sys-color-on-primary)';
      var words = String(p.name).trim().split(/\s+/);
      var ini = words.length > 1
        ? (words[0][0] + words[words.length - 1][0])
        : String(p.name).slice(0, 2);
      initials.textContent = ini.toUpperCase();
      disc.appendChild(initials);

      var hostMount = document.createElement('div');
      u.fill(hostMount);
      hostMount.style.borderRadius = '50%';
      hostMount.style.overflow = 'hidden';
      disc.appendChild(hostMount);

      var ring = document.createElement('div');
      u.fill(ring);
      ring.style.borderRadius = '50%';
      ring.style.border = '0.55cqw solid var(--md-sys-color-primary)';
      ring.style.opacity = '0';
      disc.appendChild(ring);

      el.appendChild(disc);

      var handle = document.createElement('div');
      handle.style.fontFamily = 'var(--cl-font-body)';
      handle.style.fontSize = '5.4cqw';
      handle.style.fontWeight = '800';
      handle.style.color = 'var(--md-sys-color-on-surface)';
      handle.style.opacity = '0';
      handle.textContent = p.handle;
      el.appendChild(handle);

      var note = document.createElement('div');
      note.style.fontFamily = 'var(--cl-font-body)';
      note.style.fontSize = '3.6cqw';
      note.style.fontWeight = '600';
      note.style.color = 'var(--md-sys-color-on-surface-variant)';
      note.style.opacity = '0';
      note.textContent = p.note;
      el.appendChild(note);

      /* Button: base label under, primary fill sweeps over it. */
      var btn = document.createElement('div');
      btn.style.position = 'relative';
      btn.style.width = '56cqw';
      btn.style.height = '10.6cqh';
      btn.style.borderRadius = '999px';
      btn.style.background = 'var(--md-sys-color-secondary-container)';
      btn.style.opacity = '0';
      btn.style.overflow = 'hidden';

      var base = document.createElement('div');
      u.fill(base);
      base.style.display = 'flex';
      base.style.alignItems = 'center';
      base.style.justifyContent = 'center';
      base.style.fontFamily = 'var(--cl-font-display)';
      base.style.fontSize = '4.6cqw';
      base.style.letterSpacing = '0.05em';
      base.style.color = 'var(--md-sys-color-on-secondary-container)';
      base.textContent = String(p.label).toUpperCase();
      btn.appendChild(base);

      var fillL = document.createElement('div');
      u.fill(fillL);
      fillL.style.background = 'var(--md-sys-color-primary)';
      fillL.style.clipPath = 'inset(0 100% 0 0)';
      fillL.style.display = 'flex';
      fillL.style.alignItems = 'center';
      fillL.style.justifyContent = 'center';
      fillL.style.gap = '2.4cqw';
      btn.appendChild(fillL);

      var done = document.createElement('div');
      done.style.fontFamily = 'var(--cl-font-display)';
      done.style.fontSize = '4.6cqw';
      done.style.letterSpacing = '0.05em';
      done.style.color = 'var(--md-sys-color-on-primary)';
      done.textContent = String(p.doneLabel).toUpperCase();
      fillL.appendChild(done);

      var svgNS = 'http://www.w3.org/2000/svg';
      var csvg = document.createElementNS(svgNS, 'svg');
      csvg.setAttribute('viewBox', '0 0 10 8');
      csvg.style.width = '4.2cqw';
      csvg.style.height = '3.4cqw';
      var cpath = document.createElementNS(svgNS, 'path');
      cpath.setAttribute('d', 'M1 4.2 L3.8 6.8 L9 1.2');
      cpath.setAttribute('fill', 'none');
      cpath.setAttribute('stroke', 'var(--md-sys-color-on-primary)');
      cpath.setAttribute('stroke-width', '1.7');
      cpath.setAttribute('stroke-linecap', 'round');
      cpath.setAttribute('stroke-linejoin', 'round');
      cpath.setAttribute('pathLength', '1');
      cpath.style.strokeDasharray = '1';
      cpath.style.strokeDashoffset = '1';
      csvg.appendChild(cpath);
      fillL.appendChild(csvg);

      el.appendChild(btn);

      /* ---------- confetti: closed-form projectiles ---------- */
      var parts = [];
      if (p.confetti) {
        var rng = E.wobble(21);
        var COLORS = ['var(--md-sys-color-primary)', 'var(--md-sys-color-tertiary)', 'var(--md-sys-color-secondary)'];
        for (var i = 0; i < 14; i++) {
          var ang = (-90 + (rng() - 0.5) * 130) * Math.PI / 180;
          var v = 50 + rng() * 40; /* cqh/s — apex rise v^2/2g ~ 10-34cqh */
          var prt = document.createElement('div');
          prt.style.position = 'absolute';
          prt.style.width = (0.9 + rng() * 0.9).toFixed(2) + 'cqw';
          prt.style.height = (0.9 + rng() * 0.9).toFixed(2) + 'cqw';
          prt.style.borderRadius = '22%';
          prt.style.background = COLORS[i % 3];
          prt.style.opacity = '0';
          prt.style.left = '50%';
          prt.style.top = '50%';
          el.appendChild(prt);
          parts.push({
            el: prt,
            vx: Math.cos(ang) * v,
            vy: Math.sin(ang) * v,
            g: 120,
            rot0: rng() * 360,
            w: (rng() > 0.5 ? 1 : -1) * (200 + rng() * 260),
            delay: p.fillAt + p.fillDur + 0.06 + i * 0.014
          });
        }
      }

      /* Button center measured on first paint (layout, transform-free). */
      var measured = false, cxPct = 50, cyPct = 50;
      function measure() {
        if (measured || !el.offsetWidth) return;
        measured = true;
        var x = btn.offsetLeft, y = btn.offsetTop, node = btn.offsetParent;
        while (node && node !== el) {
          x += node.offsetLeft; y += node.offsetTop;
          node = node.offsetParent;
        }
        cxPct = (x + btn.offsetWidth / 2) / el.offsetWidth * 100;
        cyPct = (y + btn.offsetHeight / 2) / el.offsetHeight * 100;
        for (var j = 0; j < parts.length; j++) {
          parts[j].el.style.left = cxPct.toFixed(2) + '%';
          parts[j].el.style.top = cyPct.toFixed(2) + '%';
        }
      }

      var tOutAt = Infinity;

      function paint(t) {
        measure();
        var okAll = tOutAt === Infinity ? 0 : E.seg(t, tOutAt - 0.3, 0.3);

        /* Pop-in chain. */
        var dS = Math.min(1.1, E.spring('pop', t - p.popAt));
        disc.style.opacity = String(u.clamp(E.quadOut(E.seg(t, p.popAt, 0.12)), 0, 1));
        disc.style.transform = 'scale(' + (0.6 + 0.4 * dS).toFixed(4) + ')';
        var rk = E.quadOut(E.seg(t, p.popAt + 0.05, 0.5));
        ring.style.opacity = (0.8 * rk * (1 - rk) * 4).toFixed(3);
        ring.style.transform = 'scale(' + (1 + rk * 0.22).toFixed(4) + ')';

        var hk = E.emphDecel(E.seg(t, p.popAt + 0.25, 0.35));
        handle.style.opacity = hk.toFixed(3);
        handle.style.transform = 'translateY(' + ((1 - hk) * 1.2).toFixed(3) + 'cqh)';

        var nk = E.emphDecel(E.seg(t, p.popAt + 0.42, 0.35));
        note.style.opacity = nk.toFixed(3);

        var bS = Math.min(1.08, E.spring('snap', t - p.popAt + 0.55));
        btn.style.opacity = String(u.clamp(E.quadOut(E.seg(t, p.popAt + 0.55, 0.12)), 0, 1));
        btn.style.transform = 'scale(' + (0.86 + 0.14 * bS).toFixed(4) + ')';

        /* Fill sweep + check. */
        var fk = E.emphDecel(E.seg(t, p.fillAt, p.fillDur));
        fillL.style.clipPath = 'inset(0 ' + ((1 - fk) * 100).toFixed(3) + '% 0 0)';
        cpath.style.strokeDashoffset = (1 - E.cubicOut(E.seg(t, p.fillAt + p.fillDur + 0.05, 0.22))).toFixed(4);

        /* Handle celebrates the follow with a micro pulse. */
        var hp = E.pulse(t, p.fillAt + p.fillDur + 0.1, 0.5);
        handle.style.transform = 'translateY(' + ((1 - hk) * 1.2).toFixed(3) + 'cqh) scale(' + (1 + hp * 0.045).toFixed(4) + ')';

        /* Confetti physics. */
        for (var j = 0; j < parts.length; j++) {
          var q = parts[j];
          var tl = t - q.delay;
          if (tl <= 0) { q.el.style.opacity = '0'; continue; }
          var x = q.vx * tl;
          var y = q.vy * tl + 0.5 * q.g * tl * tl;
          var tApex = -q.vy / q.g;
          var fade = u.clamp(1 - (tl - tApex) / 0.5, 0, 1);
          var sIn = u.clamp(tl / 0.06, 0, 1);
          q.el.style.opacity = (fade * sIn).toFixed(3);
          q.el.style.transform =
            'translate(' + x.toFixed(2) + 'cqh, ' + y.toFixed(2) + 'cqh) rotate(' + (q.rot0 + q.w * tl).toFixed(1) + 'deg)';
        }

        el.style.opacity = String(u.clamp(E.quadOut(E.seg(t, 0.05, 0.2)) * (1 - okAll), 0, 1));
        el.style.transform = 'translateY(' + (okAll * 2.4).toFixed(3) + 'cqh)';
      }
      return {
        el: el,
        hostMount: hostMount,
        seek: paint,
        setTimeWindow: function (tIn, tOut) { tOutAt = tOut; }
      };
    }
  });
})(window.CueLib);
