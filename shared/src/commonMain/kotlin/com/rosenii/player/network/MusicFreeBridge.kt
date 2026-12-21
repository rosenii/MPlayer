package com.rosenii.player.network

/** CommonJS wrappers and host protocol shared by both QuickJS implementations. */
object MusicFreeBridge {
    fun wrap(script: String): String = "var __plugin = (function(){ var module = { exports: {} }; var exports = module.exports; " +
        "var __musicfree_require = require;\n" + script + "\n;return module.exports; })();"

    const val RESULT_HELPERS =
        "var done = function(v){ host.call('done', JSON.stringify(v === undefined ? null : v), ''); }; " +
            "var fail = function(e){ host.call('fail', String(e && e.message ? e.message : e), ''); };"

    /** Globals and `require` for the plugin scripts (see the class comment). */
    val PRELUDE = """
var global = globalThis;
var host = { call: function(op, a, b){ return __hostCall(op, a, b); } };
var window = globalThis;
var self = globalThis;
var __userVariables = {};
var env = {
  appVersion: '0.6.0', os: 'android', lang: 'zh-CN', userVariables: __userVariables,
  getUserVariables: function(){ return __userVariables; }, capabilities: {}
};
var process = { env: env, platform: 'android', version: '0.6.0' };
var crypto = { getRandomValues: function(a){
  var bytes = new Uint8Array(a.buffer, a.byteOffset, a.byteLength);
  var hex = host.call('random', String(bytes.length), '');
  for (var i = 0; i < bytes.length; i++) bytes[i] = parseInt(hex.substr(i * 2, 2), 16);
  return a;
} };
var console = {};
['log', 'info', 'warn', 'error', 'debug'].forEach(function(k){
  console[k] = function(){ host.call('log', Array.prototype.map.call(arguments, String).join(' '), ''); };
});
var __timers = [];
var __timerId = 0;
function setTimeout(fn, ms){
  var args = Array.prototype.slice.call(arguments, 2);
  __timers.push({ id: ++__timerId, at: Date.now() + (ms || 0), fn: function(){ fn.apply(null, args); } });
  return __timerId;
}
function clearTimeout(id){ __timers = __timers.filter(function(t){ return t.id !== id; }); }
function setInterval(){ return 0; }
function clearInterval(){}
function __drain(){
  var now = Date.now();
  var due = __timers.filter(function(t){ return t.at <= now; }).sort(function(a, b){ return a.at - b.at || a.id - b.id; });
  due.forEach(function(t){
    if (__timers.indexOf(t) < 0) return;
    clearTimeout(t.id);
    try { t.fn(); } catch (e) {}
  });
}
var __pending = {};
function __send(request){
  return new Promise(function(resolve){ __pending[host.call('http', request, '')] = resolve; });
}
function __httpDone(id){
  var resolve = __pending[id];
  delete __pending[id];
  if (resolve) resolve(host.call('take', String(id), ''));
}

function __utf8hex(s){ return host.call('utf8hex', String(s), ''); }
function __bytes(x){ return (x && typeof x === 'object' && typeof x.hex === 'string') ? x.hex : __utf8hex(x); }

var Buffer = {
  isBuffer: function(){ return false; },
  from: function(x, enc){
    var hex = enc === 'base64' ? host.call('b642hex', String(x), '') : enc === 'hex' ? String(x) : __utf8hex(x);
    return {
      toString: function(e){
        if (e === 'base64') return host.call('hex2b64', hex, '');
        if (e === 'hex') return hex;
        return host.call('hex2utf8', hex, '');
      }
    };
  }
};
/* Like the browser's: one character per byte, not UTF-8 (binary data must survive the round trip). */
function btoa(s){
  var hex = '';
  s = String(s);
  for (var i = 0; i < s.length; i++) hex += (256 + (s.charCodeAt(i) & 255)).toString(16).slice(1);
  return host.call('hex2b64', hex, '');
}
function atob(s){
  var hex = host.call('b642hex', String(s), ''), out = '';
  for (var i = 0; i < hex.length; i += 2) out += String.fromCharCode(parseInt(hex.substr(i, 2), 16));
  return out;
}

function __qsStringify(obj){
  if (!obj) return '';
  var parts = [];
  Object.keys(obj).forEach(function(k){
    var v = obj[k];
    if (v === undefined || v === null) return;
    if (Array.isArray(v)) { v.forEach(function(x){ parts.push(encodeURIComponent(k) + '=' + encodeURIComponent(x)); }); }
    else { parts.push(encodeURIComponent(k) + '=' + encodeURIComponent(typeof v === 'object' ? JSON.stringify(v) : v)); }
  });
  return parts.join('&');
}
function __qsParse(str){
  var out = {};
  String(str || '').replace(/^\?/, '').split('&').forEach(function(p){
    if (!p) return;
    var i = p.indexOf('=');
    var k = decodeURIComponent(i < 0 ? p : p.slice(0, i));
    var v = i < 0 ? '' : decodeURIComponent(p.slice(i + 1).replace(/\+/g, ' '));
    if (k in out) { out[k] = [].concat(out[k], v); } else { out[k] = v; }
  });
  return out;
}

function __request(cfg){
  var url = cfg.url || '';
  if (cfg.baseURL && !/^https?:/i.test(url)) url = cfg.baseURL.replace(/\/+${'$'}/, '') + '/' + url.replace(/^\/+/, '');
  if (cfg.params) { var q = __qsStringify(cfg.params); if (q) url += (url.indexOf('?') >= 0 ? '&' : '?') + q; }
  var headers = Object.assign({}, cfg.headers || {});
  var body = cfg.data;
  if (body !== undefined && body !== null && typeof body !== 'string') {
    var ct = headers['Content-Type'] || headers['content-type'] || '';
    if (ct.indexOf('x-www-form-urlencoded') >= 0) { body = __qsStringify(body); }
    else { body = JSON.stringify(body); if (!ct) headers['Content-Type'] = 'application/json'; }
  }
  return __send(JSON.stringify({
    url: url, method: String(cfg.method || 'get').toUpperCase(), headers: headers,
    body: body === undefined ? null : body, timeout: cfg.timeout || 15000, follow: cfg.maxRedirects !== 0,
    binary: cfg.responseType === 'arraybuffer'
  })).then(function(raw){ return __response(cfg, raw); }).catch(function(e){
    console.warn('请求失败 ' + String(cfg.method || 'get').toUpperCase() + ' ' + String(url).replace(/^https?:\/\//, '').slice(0, 60) + ' : ' + (e && e.message || e));
    throw e;
  });
}
/* Base64 text to an ArrayBuffer of exactly the decoded bytes (what axios gives for responseType 'arraybuffer'). */
var __B64 = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
var __b64Index = null;
function __b64ToArrayBuffer(text){
  if (!__b64Index) { __b64Index = {}; for (var k = 0; k < 64; k++) __b64Index[__B64.charCodeAt(k)] = k; }
  var s = String(text), n = s.length;
  while (n > 0 && s.charCodeAt(n - 1) === 61) n--;
  var out = new Uint8Array(Math.floor(n * 3 / 4)), p = 0, buf = 0, bits = 0;
  for (var i = 0; i < n; i++) {
    var v = __b64Index[s.charCodeAt(i)];
    if (v === undefined) continue;
    buf = (buf << 6) | v; bits += 6;
    if (bits >= 8) { bits -= 8; if (p < out.length) out[p++] = (buf >> bits) & 255; buf &= (1 << bits) - 1; }
  }
  return out.buffer;
}
function __response(cfg, raw){
  var res = JSON.parse(raw);
  if (res.error) { var ne = new Error(res.error); ne.isAxiosError = true; throw ne; }
  var data = res.body;
  if (res.bodyB64 !== undefined) { data = __b64ToArrayBuffer(res.bodyB64); }
  else if (cfg.responseType !== 'text' && typeof data === 'string') {
    var t = data.replace(/^\s+/, '');
    if (t.charAt(0) === '{' || t.charAt(0) === '[') { try { data = JSON.parse(data); } catch (e) {} }
  }
  var out = { data: data, status: res.status, statusText: '', headers: res.headers, config: cfg,
    request: { responseURL: res.url, res: { responseUrl: res.url } } };
  /* axios: a validateStatus of null / false accepts every status (plugins use it to read a 3xx's `location`). */
  var vs = cfg.validateStatus;
  var ok = (vs === null || vs === false) ? true : typeof vs === 'function' ? vs(res.status) : (res.status >= 200 && res.status < 300);
  if (!ok) { var err = new Error('Request failed with status code ' + res.status); err.isAxiosError = true; err.response = out; throw err; }
  return out;
}
function __makeAxios(defaults){
  var inst = function(cfg){
    var merged = Object.assign({}, defaults, cfg);
    merged.headers = Object.assign({}, defaults.headers, (cfg || {}).headers);
    return Promise.resolve().then(function(){ return __request(merged); });
  };
  ['get', 'delete', 'head', 'options'].forEach(function(m){
    inst[m] = function(url, cfg){ return inst(Object.assign({}, cfg, { url: url, method: m })); };
  });
  ['post', 'put', 'patch'].forEach(function(m){
    inst[m] = function(url, data, cfg){ return inst(Object.assign({}, cfg, { url: url, data: data, method: m })); };
  });
  inst.request = inst;
  inst.create = function(d){ return __makeAxios(Object.assign({}, defaults, d)); };
  inst.defaults = defaults;
  inst.interceptors = { request: { use: function(){} }, response: { use: function(){} } };
  inst.default = inst;
  return inst;
}

function __unsupported(name){
  var fail = function(){ throw new Error('暂不支持插件依赖的模块「' + name + '」'); };
  return new Proxy(function(){}, {
    apply: fail, construct: fail,
    get: function(t, k){ return (k === '__esModule' || k === 'then' || typeof k === 'symbol') ? undefined : fail; }
  });
}
var __axios = __makeAxios({ headers: {} });
var __modules = {
  axios: __axios,
  buffer: { Buffer: Buffer },
  '@react-native-cookies/cookies': { get: function(){}, set: function(){}, flush: function(){} }
};
var __bundled = ['crypto-js', 'qs', 'he', 'dayjs', 'big-integer', 'cheerio', 'url', 'usp'];
function __load(name){
  if (!(name in __modules)) {
    var module = { exports: {} };
    Function('module', 'exports', host.call('module', name, ''))(module, module.exports);
    var lib = module.exports;
    if ((typeof lib === 'object' || typeof lib === 'function') && Object.isExtensible(lib) && !lib.default) lib.default = lib;
    __modules[name] = lib;
  }
  return __modules[name];
}
function require(name){
  if (name in __modules) return __modules[name];
  return __bundled.indexOf(name) >= 0 ? __load(name) : __unsupported(name);
}
/* URL / URLSearchParams are only loaded by a plugin that uses them. */
['URL:url', 'URLSearchParams:usp'].forEach(function(pair){
  var names = pair.split(':');
  Object.defineProperty(globalThis, names[0], {
    configurable: true,
    get: function(){
      delete globalThis[names[0]]; /* the polyfill looks for a native one first: that must not come back here */
      var value = __load(names[1]);
      Object.defineProperty(globalThis, names[0], { configurable: true, writable: true, value: value });
      return value;
    },
    set: function(v){ Object.defineProperty(globalThis, names[0], { configurable: true, writable: true, value: v }); }
  });
});
function fetch(url, init){
  init = init || {};
  return __send(JSON.stringify({
    url: String(url), method: String(init.method || 'GET').toUpperCase(), headers: Object.assign({}, init.headers || {}),
    body: init.body === undefined || init.body === null ? null : String(init.body), follow: init.redirect !== 'manual'
  })).then(function(raw){
    var res = JSON.parse(raw);
    if (res.error) throw new TypeError(res.error);
    return {
      status: res.status, ok: res.status >= 200 && res.status < 300, url: res.url,
      headers: { get: function(k){ var v = res.headers[String(k).toLowerCase()]; return v === undefined ? null : v; } },
      text: function(){ return Promise.resolve(res.body); },
      json: function(){ return Promise.resolve().then(function(){ return JSON.parse(res.body); }); }
    };
  });
}
"""
}
