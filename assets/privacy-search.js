(function () {
  'use strict';
  if (window.__edadealPrivateSearch || !window.Headers || !window.URL) return;
  const names = [
    'x-adid', 'x-ya-device-id', 'x-ya-uuid', 'x-device-install-referrer',
    'x-device-init-timestamp', 'x-device-model', 'x-device-manufacturer',
    'x-device-ram-class', 'x-device-timezone', 'x-real-position-latitude',
    'x-real-position-longitude', 'x-real-position-accuracy',
    'x-real-locality-geoid', 'x-real-locality-countrygeoid'
  ];
  // The POST to the suggestions endpoint is distinct from reading hints.
  const postFields = names.filter(function (k) {
    return !['x-ya-uuid'].includes(k);
  });
  function eligible(input, method) {
    try {
      const u = new URL(input, document.baseURI);
      if (u.origin !== 'https://api.edadeal.ru') return false;
      const verb = String(method || 'GET').toUpperCase();
      if (verb === 'GET' && u.pathname.startsWith('/api/search/')) return names;
      if (u.pathname === '/api/suggest/suggest') {
        if (verb === 'GET') return names;
        if (verb === 'POST') return postFields;
      }
      return false;
    } catch (_) { return false; }
  }
  if (window.fetch) {
    const next = window.fetch;
    window.fetch = function (input, init) {
      const request = input && typeof input === 'object' && input.url;
      const fields = eligible(request || input, (init && init.method) || (request && input.method));
      if (!fields) {
        return next.apply(this, arguments);
      }
      const raw = (init && init.headers) || (request && input.headers);
      if (!raw) return next.apply(this, arguments);
      const headers = new Headers(raw);
      fields.forEach(function (key) { headers.delete(key); });
      return next.call(this, input, Object.assign({}, init || {}, {headers: headers}));
    };
  }
  if (window.XMLHttpRequest) {
    const scoped = new WeakMap();
    const proto = XMLHttpRequest.prototype;
    const open = proto.open;
    const set = proto.setRequestHeader;
    proto.open = function (method, url) {
      const result = open.apply(this, arguments);
      const fields = eligible(url, method);
      if (fields) scoped.set(this, fields);
      else scoped.delete(this);
      return result;
    };
    proto.setRequestHeader = function (name) {
      if (scoped.has(this) && scoped.get(this).indexOf(String(name).toLowerCase()) !== -1) return;
      return set.apply(this, arguments);
    };
  }
  window.__edadealPrivateSearch = true;
})();
