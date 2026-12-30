// Small helper that makes these prototype pages work in a browser. It is not part of the app.
(function () {
  const get = (path, ctx) => path === 'true' ? true : path === 'false' ? false : path.split('.').reduce((o, k) => (o == null ? undefined : o[k]), ctx);
  const whole = /^\s*\{\{\s*([\w.]+)\s*\}\}\s*$/, part = /\{\{\s*([\w.]+)\s*\}\}/g;
  const fill = (s, ctx) => s.replace(part, (_, p) => { const v = get(p, ctx); return v == null || v === false ? '' : v; });
  const val = (s, ctx) => { const m = (s || '').match(whole); return m ? get(m[1], ctx) : fill(s || '', ctx); };
  function draw(node, ctx, out) {
    if (node.nodeType === 3) { out.appendChild(document.createTextNode(fill(node.nodeValue, ctx))); return; }
    if (node.nodeType !== 1) return;
    const tag = node.localName;
    if (tag === 'sc-if') { if (val(node.getAttribute('value'), ctx)) node.childNodes.forEach((c) => draw(c, ctx, out)); return; }
    if (tag === 'sc-for') { (val(node.getAttribute('list'), ctx) || []).forEach((x, i) => { const inner = { ...ctx, [node.getAttribute('as')]: x, $index: i }; node.childNodes.forEach((c) => draw(c, inner, out)); }); return; }
    const el = node.cloneNode(false);
    for (const a of [...node.attributes]) {
      const n = a.name.toLowerCase();
      if (n === 'onclick' || n === 'onchange') { el.removeAttribute(a.name); const f = val(a.value, ctx); if (typeof f === 'function') el.addEventListener(n === 'onclick' ? 'click' : 'input', (e) => f(e)); }
      else if (a.value.includes('{{')) { const v = val(a.value, ctx); if (n === 'value') el.setAttribute('value', v ?? ''); else if (v == null) el.removeAttribute(a.name); else el.setAttribute(a.name, v); }
    }
    node.childNodes.forEach((c) => draw(c, ctx, el));
    if (tag === 'textarea') el.value = el.getAttribute('value') || '';
    if (tag === 'a' && el.getAttribute('href') === '#') el.addEventListener('click', (e) => e.preventDefault());
    out.appendChild(el);
  }
  class DCLogic { constructor() { this.props = {}; } setState(x) { this.state = { ...this.state, ...(typeof x === 'function' ? x(this.state) : x) }; this.render(); } }
  document.addEventListener('DOMContentLoaded', () => {
    const src = document.querySelector('x-dc'), helmet = src.querySelector('helmet');
    if (helmet) { document.head.append(...helmet.childNodes); helmet.remove(); }
    const Page = new Function('DCLogic', document.querySelector('script[data-dc-script]').textContent + '\nreturn Component;')(DCLogic);
    const page = new Page(), root = document.createElement('div'), tpl = [...src.childNodes];
    src.replaceWith(root);
    page.render = () => {
      const at = document.activeElement, typing = at && /INPUT|TEXTAREA/.test(at.tagName) ? [...root.querySelectorAll('input,textarea')].indexOf(at) : -1, pos = typing >= 0 ? at.selectionStart : 0, y = window.scrollY;
      const box = document.createDocumentFragment(), ctx = page.renderVals();
      tpl.forEach((n) => draw(n, ctx, box)); root.replaceChildren(box); window.scrollTo(0, y);
      if (typing >= 0) { const f = root.querySelectorAll('input,textarea')[typing]; if (f) { f.focus(); try { f.setSelectionRange(pos, pos); } catch (e) { /* this field has no text cursor */ } } }
    };
    window.page = page; page.render();
  });
})();
