package com.sosplus.app

/**
 * Scripts injectés dans la page (sans modifier le code de la plateforme) :
 *  - accord des barres système avec le thème de la page ;
 *  - pont vers les notifications natives (compteur non lu) ;
 *  - remplacement des messages d'erreur techniques par un texte clair.
 */
internal object WebScripts {

    val INJECTED_SCRIPTS = """
(function(){
  try {
    if (!window.__sosTheme) {
      window.__sosTheme = true;
      var lastColor = '';
      function readColor(){
        try {
          if (document.querySelector('.auth-dark')) return '#101318';
          if (document.querySelector('.admin-dark')) return '#0b0f16';
          return document.documentElement.classList.contains('dark') ? '#101318' : '#F7F8FC';
        } catch (e) { return '#101318'; }
      }
      var scheduled = false;
      function sendColor(){
        if (scheduled) return;
        scheduled = true;
        requestAnimationFrame(function(){
          scheduled = false;
          var c = readColor();
          if (c.toLowerCase() !== lastColor) {
            lastColor = c.toLowerCase();
            try { if (window.SosAndroid && window.SosAndroid.setThemeColor) window.SosAndroid.setThemeColor(c); } catch (e) {}
          }
        });
      }
      new MutationObserver(sendColor).observe(document.documentElement, { attributes: true, attributeFilter: ['class','data-theme'] });
      if (document.body) new MutationObserver(sendColor).observe(document.body, { childList: true, subtree: true });
      sendColor();
    }
  } catch (e) {}
})();
(function(){
  try {
    if (window.__sosBell) return;
    window.__sosBell = true;
    var lastCount = null;
    function checkBell(){
      var el = document.querySelector('button[aria-label="Notifications"] span');
      var t = el ? (el.textContent || '').trim() : '0';
      if (t !== lastCount) {
        lastCount = t;
        try { if (window.SosAndroid && window.SosAndroid.onUnreadCount) window.SosAndroid.onUnreadCount(t); } catch (e) {}
      }
    }
    new MutationObserver(checkBell).observe(document.documentElement, { subtree: true, childList: true, characterData: true });
    setInterval(checkBell, 3000);
    checkBell();
  } catch (e) {}
})();
(function(){
  try {
    if (window.__sosTechGuard) return;
    window.__sosTechGuard = true;
    var re = /(\[CONVEX|Convex.*(error|failed|invalid)|Server Error|Minified React error|Cannot read propert|TypeError:|ReferenceError:|Uncaught |Failed to fetch|ERR_CONNECTION|net::ERR_|WebSocket.*fail|ChunkLoadError|Loading chunk .* failed)/i;
    var friendly = 'Une erreur technique est survenue. Réessayez dans un instant.';
    function cleanNode(node){
      if (!node || node.nodeType !== 1) return;
      var els = [];
      try {
        if (node.matches && node.matches('[role="alert"],[data-sonner-toast]')) els.push(node);
        if (node.querySelectorAll) {
          var q = node.querySelectorAll('[role="alert"],[data-sonner-toast]');
          for (var i = 0; i < q.length; i++) els.push(q[i]);
        }
      } catch (e) {}
      for (var j = 0; j < els.length; j++) {
        var el = els[j];
        if (el.getAttribute && el.getAttribute('data-sos-clean') === '1') continue;
        var txt = el.textContent || '';
        if (re.test(txt)) {
          el.textContent = friendly;
          if (el.setAttribute) el.setAttribute('data-sos-clean', '1');
        }
      }
    }
    new MutationObserver(function(muts){
      for (var i = 0; i < muts.length; i++) {
        var added = muts[i].addedNodes;
        for (var j = 0; j < added.length; j++) cleanNode(added[j]);
      }
    }).observe(document.documentElement, { subtree: true, childList: true });
    if (document.body) cleanNode(document.body);
  } catch (e) {}
})();
        """.trimIndent()
}
