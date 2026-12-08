/**
 * text.js — CueLib.Text: utilidades tipográficas deterministas para cards.
 *
 * splitWords y splitChars producen spans inline-block en orden de lectura,
 * con marca de highlight (*asteriscos* -> hl:true). Los spans no llevan
 * animación: la card escribe su estado absoluto en seek(t).
 *
 * API:
 *   C.Text.splitWords(el, text)  -> [{ el, text, hl }]  (espacios como nodos de texto)
 *   C.Text.splitChars(el, text)  -> [{ el, text, hl }]  (por carácter, conserva espacios)
 */
(function (root) {
  'use strict';

  function makeSpan(txt, hl) {
    var s = document.createElement('span');
    s.style.display = 'inline-block';
    s.style.opacity = '0';
    s.textContent = txt;
    return { el: s, text: txt, hl: hl };
  }

  /**
   * Divide por palabras. Los tokens con *asteriscos* quedan marcados hl:true
   * (se limpian los asteriscos y se conserva la puntuación alrededor).
   */
  function splitWords(el, text) {
    var out = [];
    var raw = String(text || '').trim().split(/\s+/);
    for (var i = 0; i < raw.length; i++) {
      var tok = raw[i];
      var hl = tok.indexOf('*') !== -1;
      var clean = tok.replace(/\*/g, '');
      if (!clean) continue;
      var w = makeSpan(clean, hl);
      el.appendChild(w.el);
      out.push(w);
      if (i < raw.length - 1) el.appendChild(document.createTextNode(' '));
    }
    return out;
  }

  /**
   * Divide por caracteres manteniendo las palabras como bloques contiguos:
   * cada palabra es un inline-block wrapper (evita cortes de línea internos)
   * y cada carácter un span animable dentro del wrapper.
   */
  function splitChars(el, text) {
    var out = [];
    var raw = String(text || '');
    var words = raw.trim().split(/\s+/);
    for (var w = 0; w < words.length; w++) {
      var tok = words[w];
      var hl = tok.indexOf('*') !== -1;
      var clean = tok.replace(/\*/g, '');
      if (!clean) continue;
      var wrap = document.createElement('span');
      wrap.style.display = 'inline-block';
      wrap.style.whiteSpace = 'nowrap';
      el.appendChild(wrap);
      for (var c = 0; c < clean.length; c++) {
        var ch = makeSpan(clean[c], hl);
        wrap.appendChild(ch.el);
        out.push(ch);
      }
      if (w < words.length - 1) el.appendChild(document.createTextNode(' '));
    }
    return out;
  }

  root.CueLib.Text = { splitWords: splitWords, splitChars: splitChars };
})(window);
