// 電子ペーパー表示用のスクリプト。ページの読み込み開始時と読み込み後に実行する。
// 文字を黒にし、画像を消す。背景は「もともと色が塗られていた要素」だけを白にし、
// 透明な要素は透明のままにする（透明な重ね合わせ用の層を白く塗って文字を隠さないため）。
(function () {
  var MARK = 'data-eink-bg';
  var css =
    '*,*::before,*::after{' +
    'color:#000!important;' +
    'background-image:none!important;' +
    'border-color:#000!important;' +
    'text-shadow:none!important;' +
    'box-shadow:none!important;' +
    'filter:none!important;' +
    'backdrop-filter:none!important;' +
    '-webkit-text-fill-color:#000!important;}' +
    '*::before,*::after{background-color:transparent!important;}' +
    '[' + MARK + ']{background-color:#fff!important;}' +
    'html,body{background-color:#fff!important;scroll-behavior:auto!important;}' +
    'img,picture,video,audio,svg,canvas,iframe,object,embed,[role=img]{display:none!important;}' +
    'a,a *{text-decoration:underline!important;}' +
    '::selection{color:#fff!important;background-color:#000!important;}';

  function addStyle() {
    if (document.getElementById('eink-style')) return;
    var s = document.createElement('style');
    s.id = 'eink-style';
    s.textContent = css;
    (document.head || document.documentElement).appendChild(s);
  }

  // 計算後の背景色が透明かどうか（rgba(...,0)、oklch(... / 0)、transparent）
  function isClear(c) {
    return c === 'transparent' || /,\s*0(\.0*)?\)$/.test(c) || /\/\s*0(\.0*)?%?\s*\)$/.test(c);
  }

  // 新しく追加された要素を調べ、背景色があるものに印を付ける。
  // 先に全部読んでから印を付けると、スタイルの再計算が1回で済む。
  function scan(root) {
    if (!root || root.nodeType !== 1) return;
    var list = [root];
    var all = root.getElementsByTagName('*');
    for (var i = 0; i < all.length; i++) list.push(all[i]);
    var hit = [];
    for (var j = 0; j < list.length; j++) {
      var el = list[j];
      if (el.hasAttribute(MARK)) continue;
      if (!isClear(getComputedStyle(el).backgroundColor)) hit.push(el);
    }
    for (var k = 0; k < hit.length; k++) hit[k].setAttribute(MARK, '');
    var media = root.querySelectorAll ? root.querySelectorAll('video,audio') : [];
    for (var m = 0; m < media.length; m++) media[m].preload = 'none';
  }

  // class や style が変わった要素は、印を外して本来の背景色を読み直す
  function recheck(els) {
    for (var i = 0; i < els.length; i++) els[i].removeAttribute(MARK);
    var hit = [];
    for (var j = 0; j < els.length; j++) {
      if (!isClear(getComputedStyle(els[j]).backgroundColor)) hit.push(els[j]);
    }
    for (var k = 0; k < hit.length; k++) hit[k].setAttribute(MARK, '');
  }

  // 動画・音声を再生させない。ストリーミング動画（YouTube など）が使う MediaSource も無効にし、
  // 動画データを細かく分けて取りに行く通信が始まらないようにする。
  if (!window.__einkMedia) {
    window.__einkMedia = true;
    try {
      HTMLMediaElement.prototype.play = function () {
        return Promise.reject(new DOMException('blocked', 'NotAllowedError'));
      };
      HTMLMediaElement.prototype.load = function () {};
      Object.defineProperty(HTMLMediaElement.prototype, 'autoplay', { get: function () { return false; }, set: function () {} });
      window.MediaSource = undefined;
      window.ManagedMediaSource = undefined;
      window.WebKitMediaSource = undefined;
    } catch (e) {}
  }

  if (window.__einkObs) {
    addStyle();
    scan(document.documentElement);
    return;
  }
  addStyle();
  scan(document.documentElement);

  window.__einkObs = new MutationObserver(function (records) {
    addStyle();
    var changed = [];
    for (var i = 0; i < records.length; i++) {
      var r = records[i];
      if (r.type === 'childList') {
        for (var j = 0; j < r.addedNodes.length; j++) scan(r.addedNodes[j]);
      } else if (r.target.nodeType === 1 && r.target.id !== 'eink-style') {
        changed.push(r.target);
      }
    }
    if (changed.length) recheck(changed);
  });
  window.__einkObs.observe(document.documentElement, {
    childList: true, subtree: true, attributes: true, attributeFilter: ['class', 'style']
  });
  document.addEventListener('DOMContentLoaded', function () { scan(document.documentElement); });
})();
