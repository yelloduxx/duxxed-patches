// Checks only header selection. No Android, network or accounts required.
const fs=require('node:fs');
const vm=require('node:vm');
const assert=require('node:assert/strict');
class MockXHR {
  open(method,url) {this.headers=new Headers();}
  setRequestHeader(k,v) {this.headers.append(k,v);}
}
const window={Headers,URL,XMLHttpRequest:MockXHR,fetch:(url,opts)=>({url,opts})};
const sandbox={window,document:{baseURI:'https://api.edadeal.ru/'},Headers,URL,XMLHttpRequest:MockXHR};
const code=fs.readFileSync(__dirname+'/assets/privacy-search.js','utf8');
vm.runInNewContext(code,sandbox);
const installed=window.fetch;
vm.runInNewContext(code,sandbox);
assert.equal(window.fetch,installed);
const x=new MockXHR();
for (const [method,url,drop] of [
  ['GET','/api/search/api/v4/search?text=milk',true],
  ['POST','/api/suggest/suggest',true],
  ['GET','/api/suggest/suggest',true],
  ['POST','/api/search/api/v4/search',false],
  ['GET','/api/suggest/suggest/other',false],
  ['GET','https://api.edadeal.ru.example.org/api/search/api/v4/search',false],
  ['GET','https://example.org/?next=/api/search/',false],
  ['POST','/api/pay',false],
  ['GET','/api/receipts',false],
  ['GET','/api/auth',false],
  ['GET','/api/search/api/v4/list',true],
  ['GET','https://api.edadeal.ru:8443/api/search/',false],
]) {
  const original=new Headers({'X-Adid':'example','X-Ya-UUID':'example','X-YA-DEVICE-ID':'example','X-Position-Latitude':'1','Accept':'application/json'});
  const req=new Request(new URL(url,sandbox.document.baseURI),{method,headers:original});
  const opts={method,headers:original,credentials:'include'};
  const result=window.fetch(url,opts);
  const requestResult=window.fetch(req);
  assert.equal(result.url,url);
  assert.equal(result.opts.credentials,'include');
  x.open(method,url);
  original.forEach((v,k)=>x.setRequestHeader(k,v));
  for(const headers of [result.opts.headers,requestResult.opts?.headers||req.headers,x.headers]){
    for (const n of ['x-adid','x-ya-device-id'])assert.equal(headers.has(n),!drop);
    const uuidRequired = method==='POST' && url==='/api/suggest/suggest';
    assert.equal(headers.has('X-Ya-UUID'),!drop || uuidRequired);
    if(uuidRequired)assert.equal(headers.get('X-Ya-UUID'),original.get('X-Ya-UUID'));
    for (const n of ['accept','x-position-latitude'])assert.equal(headers.get(n),original.get(n));
  }
  assert(original.has('x-adid'));
}
console.log('PASS WebView scope for fetch, Request, XHR and repeated injection');
