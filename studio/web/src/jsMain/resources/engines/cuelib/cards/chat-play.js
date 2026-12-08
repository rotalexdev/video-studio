/**
 * narrative/chat-play — A chat conversation plays message by message, synced to
 * the VO. Includes a typing indicator before the first message. Bubbles pop in
 * with backOut(1.4) over an absolute (t-driven) progress; colors come only from
 * M3 tokens.
 */
(function (C) {
  'use strict';
  C.register({
    id: 'narrative/chat-play',
    title: 'Chat Play',
    category: 'narrative',
    layer: 'text',
    intent: 'Play a chat conversation message by message against the VO.',
    params: {
      messages: {
        type: 'messages',
        default: [
          { side: 'out', sender: 'YO', text: 'voy a empezar el lunes' },
          { side: 'in', sender: 'ELLOS', text: 'el lunes pasado dijiste lo mismo' }
        ]
      },
      start: { type: 'number', default: 0.2, min: 0 },
      typing: { type: 'number', default: 0.8, min: 0 },
      gap: { type: 'number', default: 0.9, min: 0.2 },
      pop: { type: 'number', default: 0.18, min: 0.05 }
    },
    mount: function (stage, p) {
      var u = C.util;
      var E = C.Ease;
      var el = document.createElement('div');
      u.fill(el);
      el.style.display = 'flex';
      el.style.flexDirection = 'column';
      el.style.justifyContent = 'flex-start';
      el.style.gap = '2cqw';
      el.style.padding = '6cqw 6cqw 4cqh';

      var items = [];

      /* typing indicator bubble */
      var typeRow = document.createElement('div');
      typeRow.style.display = 'flex';
      typeRow.style.justifyContent = 'flex-start';
      var typeBubble = document.createElement('div');
      typeBubble.style.display = 'flex';
      typeBubble.style.gap = '1.2cqw';
      typeBubble.style.alignItems = 'center';
      typeBubble.style.background = 'var(--md-sys-color-surface-container-high)';
      typeBubble.style.padding = '2.6cqw 3.4cqw';
      typeBubble.style.borderRadius = '3.5cqw';
      typeBubble.style.borderBottomLeftRadius = '1cqw';
      var dots = [];
      for (var d = 0; d < 3; d++) {
        var dot = document.createElement('div');
        dot.style.width = '1.6cqw';
        dot.style.height = '1.6cqw';
        dot.style.borderRadius = '50%';
        dot.style.background = 'var(--md-sys-color-on-surface-variant)';
        dot.style.opacity = '0.35';
        typeBubble.appendChild(dot);
        dots.push(dot);
      }
      typeRow.appendChild(typeBubble);
      el.appendChild(typeRow);
      items.push({ row: typeRow, at: p.start, kind: 'typing' });

      (p.messages || []).forEach(function (m, i) {
        var row = document.createElement('div');
        row.style.display = 'flex';
        row.style.justifyContent = m.side === 'in' ? 'flex-start' : 'flex-end';

        var bubble = document.createElement('div');
        bubble.style.maxWidth = '76%';
        bubble.style.padding = '3cqw 4cqw';
        bubble.style.borderRadius = '3.5cqw';
        if (m.side === 'in') {
          bubble.style.background = 'var(--md-sys-color-surface-container-high)';
          bubble.style.color = 'var(--md-sys-color-on-surface)';
          bubble.style.borderBottomLeftRadius = '1cqw';
        } else {
          bubble.style.background = 'var(--md-sys-color-primary-container)';
          bubble.style.color = 'var(--md-sys-color-on-primary-container)';
          bubble.style.borderBottomRightRadius = '1cqw';
        }

        if (m.sender) {
          var who = document.createElement('div');
          who.style.fontSize = '3cqw';
          who.style.fontWeight = '700';
          who.style.color = 'var(--md-sys-color-primary)';
          who.style.marginBottom = '0.8cqh';
          who.textContent = m.sender;
          bubble.appendChild(who);
        }
        var txt = document.createElement('div');
        txt.style.fontSize = '4cqw';
        txt.style.lineHeight = '1.4';
        txt.textContent = m.text;
        bubble.appendChild(txt);
        row.appendChild(bubble);
        el.appendChild(row);
        items.push({ row: row, at: p.start + p.typing + i * p.gap, kind: 'msg' });
      });

      function paint(t) {
        for (var i = 0; i < items.length; i++) {
          var it = items[i];
          if (it.kind === 'typing') {
            var on = t >= it.at && t < it.at + p.typing;
            it.row.style.opacity = on ? '1' : '0';
            for (var j = 0; j < dots.length; j++) {
              dots[j].style.opacity = String(0.35 + 0.65 * Math.max(0, Math.sin((t - it.at) * 7 - j * 0.8)));
            }
          } else {
            var k = u.clamp((t - it.at) / p.pop, 0, 1);
            var bk = E.backOut(k, 1.4);
            it.row.style.opacity = String(u.clamp(bk, 0, 1));
            it.row.style.transform = 'translateY(' + ((1 - bk) * 3).toFixed(3) + 'cqw)';
          }
        }
      }
      return { el: el, seek: paint };
    }
  });
})(window.CueLib);
