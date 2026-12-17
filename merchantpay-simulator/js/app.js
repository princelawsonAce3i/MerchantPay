/*
 * MerchantPay — simulateur POC (HTML/JS sans dépendance).
 *
 * Toutes les données viennent du backend Spring Boot (/api/v1). Le PSP est SIMULÉ côté backend (/psp-sim) :
 * il ne reflète pas l'API PI-SPI réelle, dont la documentation reste à consulter.
 * Accès iPhone : même réseau que le PC, ouvrir http://<IP-PC>:8080 dans Safari puis « Sur l'écran d'accueil ».
 *
 * Architecture : un store unique (state) + update() qui planifie un rendu ; les écrans sont des fonctions
 * pures qui renvoient du HTML ; les actions passent par des attributs data-action (délégation d'événements).
 */
'use strict';

// ============================================================================ Utilitaires

const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const nf = new Intl.NumberFormat('fr-FR');
const fcfa = (n) => `${nf.format(n || 0)} FCFA`;
const time = (iso) => (iso ? new Date(iso).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit', second: '2-digit' }) : '');
const dateTime = (iso) => (iso ? new Date(iso).toLocaleString('fr-FR', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' }) : '');
const uuid = () => (crypto.randomUUID ? crypto.randomUUID() : `${Date.now()}-${Math.random().toString(16).slice(2)}`);
const initials = (s) => (s || '?').split(/\s+/).map((w) => w[0]).join('').slice(0, 2).toUpperCase();

const STATUS_LABEL = {
  CREATED: 'Créée', PENDING: 'En attente', SUCCEEDED: 'Payé', FAILED: 'Échoué', EXPIRED: 'Expiré', CANCELLED: 'Annulé',
  ACTIVE: 'Actif', SUSPENDED: 'Suspendu', PENDING_VERIFICATION: 'À vérifier',
};
const CATEGORIES = ['COMMERCE', 'RESTAURANT', 'PHARMACIE', 'SERVICES', 'TRANSPORT', 'SANTE', 'EDUCATION', 'AUTRE'];
const chip = (s) => `<span class="chip ${esc(s)}">${esc(STATUS_LABEL[s] || s)}</span>`;

const ICON = {
  home: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z"/></svg>',
  qr: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="3" y="3" width="7" height="7" rx="1"/><rect x="14" y="3" width="7" height="7" rx="1"/><rect x="3" y="14" width="7" height="7" rx="1"/><path d="M14 14h3v3h-3zM20 14v.01M14 20h.01M17 20h4v-3"/></svg>',
  list: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M8 6h13M8 12h13M8 18h13M3 6h.01M3 12h.01M3 18h.01"/></svg>',
  user: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><circle cx="12" cy="8" r="4"/><path d="M4 21a8 8 0 0 1 16 0"/></svg>',
  bell: '<svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="2"><path d="M18 8a6 6 0 1 0-12 0c0 7-3 9-3 9h18s-3-2-3-9M13.7 21a2 2 0 0 1-3.4 0"/></svg>',
  check: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="3"><path d="M5 12l5 5L20 7"/></svg>',
  alert: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5"><path d="M12 8v5M12 17h.01"/><circle cx="12" cy="12" r="9"/></svg>',
  back: '<svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="2.5"><path d="M15 18l-6-6 6-6"/></svg>',
  shield: '<svg viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2.5"><path d="M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z"/><path d="M9 12l2 2 4-4"/></svg>',
};

// ============================================================================ Store réactif

const DEMO = { email: 'demo@merchantpay.local', password: 'Demo@2026' };
const DEMO_ADMIN = { email: 'admin@merchantpay.local', password: 'Admin@Demo2026' };

const state = {
  view: 'demo',            // demo | admin | customer-only
  pspDown: false,
  logs: [],
  toasts: [],
  merchant: {
    screen: 'login',       // login | register | home | collect | qr | result | history | receipt | notifications | profile
    token: sessionStorage.getItem('mp.token'),
    profile: null,
    user: null,
    login: { email: DEMO.email, password: DEMO.password },
    register: { email: '', password: '', fullName: '', phone: '', businessName: '', category: 'COMMERCE', city: 'Lomé' },
    amount: '',
    description: '',
    ttl: 600,
    current: null,
    dashboard: null,
    history: [],
    historyFilter: '',
    receipt: null,
    notifications: { unread: 0, items: [] },
    error: null,
    busy: false,
  },
  customer: {
    screen: 'scan',        // scan | verify | psp | done
    manualRef: '',
    view: null,
    psp: null,
    alias: '+22891234567',
    pin: '',
    notify: true,
    error: null,
    busy: false,
  },
  admin: {
    token: sessionStorage.getItem('mp.adminToken'),
    login: { email: DEMO_ADMIN.email, password: DEMO_ADMIN.password },
    tab: 'payments',
    overview: null, merchants: [], payments: [], events: [], audit: [],
    error: null, busy: false,
  },
};

let renderQueued = false;
function update(mutator) {
  if (mutator) mutator(state);
  if (!renderQueued) {
    renderQueued = true;
    requestAnimationFrame(() => { renderQueued = false; render(); });
  }
}

function toast(message, kind = '') {
  const id = uuid();
  update((s) => s.toasts.push({ id, message, kind }));
  setTimeout(() => update((s) => { s.toasts = s.toasts.filter((t) => t.id !== id); }), 3500);
}

/** Journal « coulisses » : ce que fait le système, raconté pour la démonstration. */
function logEvent(tag, title, detail = '') {
  update((s) => {
    s.logs.unshift({ id: uuid(), at: new Date().toISOString(), tag, title, detail });
    s.logs = s.logs.slice(0, 120);
  });
}

// ============================================================================ Client HTTP

class ApiError extends Error {
  constructor(status, code, message, errors) { super(message); this.status = status; this.code = code; this.errors = errors; }
}

async function api(method, path, { body, token, idempotencyKey, quiet = false } = {}) {
  const headers = { Accept: 'application/json' };
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (token) headers.Authorization = `Bearer ${token}`;
  if (idempotencyKey) headers['Idempotency-Key'] = idempotencyKey;
  const t0 = performance.now();
  let res;
  try {
    res = await fetch(path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
  } catch (e) {
    logEvent('err', `${method} ${path}`, 'Backend injoignable');
    throw new ApiError(0, 'NETWORK', 'Le serveur MerchantPay est injoignable. Vérifiez qu’il est démarré.');
  }
  const text = await res.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch { data = text; }
  const ms = Math.round(performance.now() - t0);
  if (!quiet || !res.ok) logEvent(res.ok ? 'api' : 'warn', `${method} ${path}`, `HTTP ${res.status} · ${ms} ms`);
  if (!res.ok) {
    throw new ApiError(res.status, data && data.code, (data && (data.detail || data.message)) || `Erreur ${res.status}`, data && data.errors);
  }
  return data;
}

function describeError(e) {
  if (e.errors) return `${e.message} ${Object.entries(e.errors).map(([k, v]) => `${k} : ${v}`).join(' · ')}`;
  return e.message;
}

// ============================================================================ Actions — commerçant

const M = () => state.merchant;

function merchantSession(auth) {
  if (!auth.merchant) {
    throw new ApiError(403, 'NOT_MERCHANT', 'Ce compte n’est pas un compte commerçant (utilisez la console admin).');
  }
  sessionStorage.setItem('mp.token', auth.accessToken);
  update((s) => {
    s.merchant.token = auth.accessToken;
    s.merchant.user = auth.user;
    s.merchant.profile = auth.merchant;
    s.merchant.screen = 'home';
    s.merchant.error = null;
  });
  logEvent('ok', 'Session commerçant ouverte', `${auth.merchant.businessName} · jeton JWT valable jusqu’à ${time(auth.expiresAt)}`);
  refreshMerchantData();
}

async function merchantCall(fn) {
  update((s) => { s.merchant.busy = true; s.merchant.error = null; });
  try {
    return await fn();
  } catch (e) {
    if (e.status === 401 && M().token) {
      merchantLogout('Votre session a expiré. Reconnectez-vous.');
    } else {
      update((s) => { s.merchant.error = describeError(e); });
    }
    return undefined;
  } finally {
    update((s) => { s.merchant.busy = false; });
  }
}

const actions = {};

actions.merchantLogin = () => merchantCall(async () => {
  merchantSession(await api('POST', '/api/v1/auth/login', { body: M().login }));
});

actions.merchantRegister = () => merchantCall(async () => {
  merchantSession(await api('POST', '/api/v1/auth/register', { body: M().register }));
  toast('Bienvenue sur MerchantPay !', 'ok');
});

function merchantLogout(message) {
  sessionStorage.removeItem('mp.token');
  stopPolling();
  update((s) => {
    Object.assign(s.merchant, { token: null, user: null, profile: null, screen: 'login', current: null, dashboard: null, error: message || null });
  });
}
actions.merchantLogout = () => merchantLogout();

async function refreshMerchantData() {
  if (!M().token) return;
  try {
    const [profile, dashboard, notifications] = await Promise.all([
      api('GET', '/api/v1/merchants/me', { token: M().token, quiet: true }),
      api('GET', '/api/v1/dashboard/summary', { token: M().token, quiet: true }),
      api('GET', '/api/v1/notifications', { token: M().token, quiet: true }),
    ]);
    update((s) => { s.merchant.profile = profile; s.merchant.dashboard = dashboard; s.merchant.notifications = notifications; });
  } catch (e) {
    if (e.status === 401) merchantLogout('Votre session a expiré. Reconnectez-vous.');
  }
}

actions.go = (el) => {
  const screen = el.dataset.screen;
  update((s) => { s.merchant.screen = screen; s.merchant.error = null; });
  if (screen === 'home') refreshMerchantData();
  if (screen === 'history') loadHistory();
  if (screen === 'notifications') markNotificationsRead();
};

actions.key = (el) => update((s) => {
  const k = el.dataset.key;
  let a = s.merchant.amount;
  if (k === 'del') a = a.slice(0, -1);
  else if (k === 'clear') a = '';
  else if (a.length < 7) a = (a + k).replace(/^0+/, '');
  s.merchant.amount = a;
});
actions.quick = (el) => update((s) => { s.merchant.amount = el.dataset.amount; });

let pollTimer = null;
function stopPolling() { clearInterval(pollTimer); pollTimer = null; }

actions.createPayment = () => merchantCall(async () => {
  const amount = Number(M().amount);
  if (!amount) throw new ApiError(400, 'AMOUNT', 'Saisissez un montant.');
  // Clé d'idempotence : si le réseau coupe et que l'on renvoie, le backend ne crée pas de doublon.
  const pr = await api('POST', '/api/v1/payment-requests', {
    token: M().token,
    idempotencyKey: `sim-${uuid()}`,
    body: { amount, description: M().description || null, expiresInSeconds: Number(M().ttl) },
  });
  update((s) => { s.merchant.current = pr; s.merchant.screen = pr.status === 'PENDING' ? 'qr' : 'result'; });
  if (pr.status === 'PENDING') {
    logEvent('psp', 'Paiement initialisé auprès du PSP', `Réf. ${pr.reference} → PSP ${pr.pspReference}. QR dynamique généré, expire à ${time(pr.expiresAt)}.`);
    startPolling(pr.id);
  } else {
    logEvent('warn', 'Initialisation PSP impossible', pr.failureReason || '');
  }
});

function startPolling(id) {
  stopPolling();
  pollTimer = setInterval(async () => {
    try {
      const pr = await api('GET', `/api/v1/payment-requests/${id}`, { token: M().token, quiet: true });
      const previous = M().current && M().current.status;
      if (pr.status !== previous) {
        update((s) => { s.merchant.current = { ...pr, qrImage: s.merchant.current && s.merchant.current.qrImage }; });
        logEvent(pr.status === 'SUCCEEDED' ? 'ok' : 'warn', `Demande ${pr.reference} : ${STATUS_LABEL[pr.status]}`,
          pr.status === 'SUCCEEDED' ? 'Confirmé par le backend après vérification auprès du PSP.' : (pr.failureReason || ''));
      }
      if (['SUCCEEDED', 'FAILED', 'EXPIRED', 'CANCELLED'].includes(pr.status)) {
        stopPolling();
        update((s) => { if (s.merchant.screen === 'qr') s.merchant.screen = 'result'; });
        if (pr.status === 'SUCCEEDED') toast(`Paiement reçu : ${fcfa(pr.amount)}`, 'ok');
        refreshMerchantData();
      }
    } catch (e) {
      if (e.status === 401) merchantLogout('Votre session a expiré.');
    }
  }, 1500);
}

actions.cancelPayment = () => merchantCall(async () => {
  const pr = await api('POST', `/api/v1/payment-requests/${M().current.id}/cancel`, { token: M().token });
  stopPolling();
  update((s) => { s.merchant.current = pr; s.merchant.screen = 'result'; });
});

actions.newPayment = () => update((s) => {
  stopPolling();
  s.merchant.amount = ''; s.merchant.description = ''; s.merchant.current = null; s.merchant.screen = 'collect';
});

async function loadHistory() {
  await merchantCall(async () => {
    const f = M().historyFilter;
    const items = await api('GET', `/api/v1/payment-requests?limit=50${f ? `&status=${f}` : ''}`, { token: M().token });
    update((s) => { s.merchant.history = items; });
  });
}
actions.filter = (el) => { update((s) => { s.merchant.historyFilter = el.dataset.status; }); loadHistory(); };

actions.openReceipt = (el) => merchantCall(async () => {
  const id = el.dataset.id;
  const receipt = await api('GET', `/api/v1/payment-requests/${id}/receipt`, { token: M().token });
  update((s) => { s.merchant.receipt = receipt; s.merchant.screen = 'receipt'; });
});
actions.openCurrentReceipt = () => actions.openReceipt({ dataset: { id: M().current.id } });
actions.printReceipt = () => window.print();

async function markNotificationsRead() {
  try {
    const n = await api('POST', '/api/v1/notifications/read-all', { token: M().token, quiet: true });
    // On garde l'affichage « non lu » le temps de la consultation, puis on remet le compteur à zéro.
    update((s) => { s.merchant.notifications = { ...n, items: s.merchant.notifications.items.length ? s.merchant.notifications.items : n.items }; s.merchant.notifications.unread = 0; });
  } catch { /* sans gravité */ }
}

// ============================================================================ Actions — client et PSP

const C = () => state.customer;

async function customerCall(fn) {
  update((s) => { s.customer.busy = true; s.customer.error = null; });
  try { return await fn(); } catch (e) { update((s) => { s.customer.error = describeError(e); }); return undefined; } finally { update((s) => { s.customer.busy = false; }); }
}

async function scanReference(ref) {
  const view = await api('GET', `/api/v1/public/pay/${encodeURIComponent(ref)}`);
  logEvent('api', 'QR scanné par le client', `${view.merchantName} · ${fcfa(view.amount)} · ${STATUS_LABEL[view.status]}`);
  update((s) => { s.customer.view = view; s.customer.screen = 'verify'; });
}

actions.scan = () => customerCall(async () => {
  const shown = M().current && M().screen === 'qr' ? M().current.reference : null;
  const ref = (C().manualRef || '').trim() || shown;
  if (!ref) throw new ApiError(0, 'NO_QR', 'Aucun QR Code affiché sur le téléphone du commerçant. Créez d’abord une demande de paiement.');
  await scanReference(ref);
});

actions.customerContinue = () => customerCall(async () => {
  const v = C().view;
  if (!v.pspReference) throw new ApiError(0, 'NOT_PAYABLE', 'Cette demande ne peut plus être payée.');
  const psp = await api('GET', `/psp-sim/sessions/${v.pspReference}`);
  update((s) => { s.customer.psp = psp; s.customer.pin = ''; s.customer.screen = 'psp'; });
  logEvent('psp', 'Client redirigé vers le parcours sécurisé du PSP', 'MerchantPay ne voit jamais le code secret du client.');
});

actions.customerReset = () => update((s) => { Object.assign(s.customer, { screen: 'scan', view: null, psp: null, pin: '', error: null, manualRef: '' }); });

actions.pinKey = (el) => update((s) => {
  const k = el.dataset.key;
  if (k === 'del') s.customer.pin = s.customer.pin.slice(0, -1);
  else if (s.customer.pin.length < 4) s.customer.pin += k;
});

let deliveryWatch = null;
function watchDeliveries(pspRef) {
  clearInterval(deliveryWatch);
  let seen = (C().psp && C().psp.deliveries.length) || 0;
  let rounds = 0;
  deliveryWatch = setInterval(async () => {
    rounds += 1;
    try {
      const psp = await api('GET', `/psp-sim/sessions/${pspRef}`, { quiet: true });
      psp.deliveries.slice(seen).forEach(describeDelivery);
      seen = psp.deliveries.length;
      update((s) => { s.customer.psp = psp; });
    } catch { /* ignoré */ }
    if (rounds > 12) clearInterval(deliveryWatch);
  }, 700);
}

function describeDelivery(d) {
  const kind = { NORMAL: 'Notification PSP', REPLAY: 'Notification rejouée', FORGED: 'Notification falsifiée' }[d.kind];
  if (d.httpStatus === 200 && d.kind === 'REPLAY') {
    logEvent('ok', `${kind} → HTTP 200`, 'Même eventId déjà traité : ignorée sans effet (idempotence). Aucun double encaissement.');
  } else if (d.httpStatus === 200) {
    logEvent('ok', `${kind} → HTTP 200`, 'Signature HMAC vérifiée, horodatage contrôlé, puis statut re-confirmé auprès du PSP avant enregistrement.');
  } else if (d.httpStatus === 401) {
    logEvent('err', `${kind} → HTTP 401`, 'Signature invalide : notification rejetée et journalisée (WEBHOOK_REJECTED). Aucun effet sur le paiement.');
  } else if (d.httpStatus == null) {
    logEvent('warn', `${kind} non délivrée`, d.note || '');
  } else {
    logEvent('warn', `${kind} → HTTP ${d.httpStatus}`, d.note || '');
  }
}

actions.pspPay = (el) => customerCall(async () => {
  const outcome = el.dataset.outcome;
  if (outcome === 'SUCCEEDED' && C().pin.length < 4) throw new ApiError(0, 'PIN', 'Saisissez votre code secret (4 chiffres).');
  const psp = await api('POST', `/psp-sim/sessions/${C().psp.pspReference}/pay`, {
    body: { outcome, payerAlias: C().alias, sendNotification: C().notify },
  });
  update((s) => { s.customer.psp = psp; s.customer.screen = 'done'; s.customer.pin = ''; });
  logEvent('psp', outcome === 'SUCCEEDED' ? 'Le client valide le paiement chez le PSP' : 'Le PSP refuse le paiement',
    C().notify ? 'Le PSP va notifier MerchantPay (webhook signé).' : 'Notification volontairement perdue : le backend réconciliera en interrogeant le PSP.');
  watchDeliveries(psp.pspReference);
});

function currentPspRef() {
  return (C().psp && C().psp.pspReference) || (M().current && M().current.pspReference);
}

actions.replay = () => customerCall(async () => {
  const ref = currentPspRef();
  if (!ref) throw new ApiError(0, 'NONE', 'Aucun paiement en cours.');
  const psp = await api('POST', `/psp-sim/sessions/${ref}/replay-notification`);
  update((s) => { s.customer.psp = psp; });
  watchDeliveries(ref);
});

actions.forged = () => customerCall(async () => {
  const ref = currentPspRef();
  if (!ref) throw new ApiError(0, 'NONE', 'Aucun paiement en cours.');
  logEvent('warn', 'Attaque simulée', 'Un tiers envoie une fausse notification « paiement réussi » sans connaître la clé du PSP.');
  const psp = await api('POST', `/psp-sim/sessions/${ref}/forged-notification`);
  update((s) => { s.customer.psp = psp; });
  watchDeliveries(ref);
});

actions.togglePspDown = async (el) => {
  const unavailable = el.checked;
  try {
    await api('PUT', '/psp-sim/config', { body: { unavailable } });
    update((s) => { s.pspDown = unavailable; });
    logEvent(unavailable ? 'warn' : 'ok', unavailable ? 'Panne PSP simulée' : 'PSP rétabli', unavailable ? 'Les prochaines initialisations échoueront proprement.' : '');
  } catch (e) { toast(e.message, 'warn'); }
};

// ============================================================================ Actions — administration

const A = () => state.admin;

async function adminCall(fn) {
  update((s) => { s.admin.busy = true; s.admin.error = null; });
  try { return await fn(); } catch (e) {
    if (e.status === 401) { sessionStorage.removeItem('mp.adminToken'); update((s) => { s.admin.token = null; s.admin.error = 'Session expirée.'; }); } else update((s) => { s.admin.error = describeError(e); });
    return undefined;
  } finally { update((s) => { s.admin.busy = false; }); }
}

actions.adminLogin = () => adminCall(async () => {
  const auth = await api('POST', '/api/v1/auth/login', { body: A().login });
  if (!auth.user.roles.includes('ADMIN')) throw new ApiError(403, 'NOT_ADMIN', 'Ce compte n’a pas le rôle administrateur.');
  sessionStorage.setItem('mp.adminToken', auth.accessToken);
  update((s) => { s.admin.token = auth.accessToken; });
  await loadAdmin();
});

async function loadAdmin() {
  if (!A().token) return;
  await adminCall(async () => {
    const t = A().token;
    const [overview, merchants, payments, events, audit] = await Promise.all([
      api('GET', '/api/v1/admin/overview', { token: t, quiet: true }),
      api('GET', '/api/v1/admin/merchants', { token: t, quiet: true }),
      api('GET', '/api/v1/admin/payment-requests?limit=100', { token: t, quiet: true }),
      api('GET', '/api/v1/admin/webhook-events?limit=100', { token: t, quiet: true }),
      api('GET', '/api/v1/admin/audit-logs?limit=200', { token: t, quiet: true }),
    ]);
    update((s) => Object.assign(s.admin, { overview, merchants, payments, events, audit }));
  });
}
actions.adminRefresh = () => loadAdmin();
actions.adminTab = (el) => { update((s) => { s.admin.tab = el.dataset.tab; }); if (el.dataset.tab === 'pispi' && !state.admin.pispi) actions.pispiCheck(); };
actions.pispiCheck = () => adminCall(async () => {
  update((s) => { s.admin.pispiBusy = true; });
  try {
    const st = await api('GET', '/api/v1/admin/pispi/status', { token: state.admin.token, quiet: true });
    update((s) => { s.admin.pispi = st; });
  } finally { update((s) => { s.admin.pispiBusy = false; }); }
});
actions.adminLogout = () => { sessionStorage.removeItem('mp.adminToken'); update((s) => { s.admin.token = null; }); };
actions.adminSetStatus = (el) => adminCall(async () => {
  await api('POST', `/api/v1/admin/merchants/${el.dataset.id}/status`, {
    token: A().token, body: { status: el.dataset.status, reason: 'Action depuis la console de démonstration' },
  });
  toast(el.dataset.status === 'SUSPENDED' ? 'Marchand suspendu' : 'Marchand réactivé', 'warn');
  await loadAdmin();
});

actions.view = (el) => {
  update((s) => { s.view = el.dataset.view; });
  if (el.dataset.view === 'admin') loadAdmin();
};
actions.clearLogs = () => update((s) => { s.logs = []; });
actions.toggleNotify = (el) => update((s) => { s.customer.notify = el.checked; });

// ============================================================================ Écrans — commerçant

function merchantScreen() {
  const m = M();
  if (!m.token) return m.screen === 'register' ? registerScreen() : loginScreen();
  const screens = { home: homeScreen, collect: collectScreen, qr: qrScreen, result: resultScreen, history: historyScreen, receipt: receiptScreen, notifications: notificationsScreen, profile: profileScreen };
  const body = (screens[m.screen] || homeScreen)();
  const tab = (id, label, icon, current) => `<button data-action="go" data-screen="${id}" ${current ? 'aria-current="page"' : ''}>${icon}${label}</button>`;
  const active = ['qr', 'result'].includes(m.screen) ? 'collect' : m.screen === 'receipt' ? 'history' : m.screen;
  return `<div class="screen">${body}</div>
    <nav class="tabbar" aria-label="Navigation commerçant">
      ${tab('home', 'Accueil', ICON.home, active === 'home')}
      ${tab('collect', 'Encaisser', ICON.qr, active === 'collect')}
      ${tab('history', 'Historique', ICON.list, active === 'history')}
      ${tab('profile', 'Profil', ICON.user, active === 'profile')}
    </nav>`;
}

const errorBox = (msg) => (msg ? `<div class="alert error" role="alert">${ICON.alert.replace('<svg', '<svg width="18" height="18"')}<span>${esc(msg)}</span></div>` : '');

function loginScreen() {
  const m = M();
  return `<div class="screen"><div class="app-header"><div><h1>MerchantPay</h1><p>Encaissez par QR Code, simplement.</p></div></div>
    <form class="screen-pad" data-submit="merchantLogin">
      ${errorBox(m.error)}
      <label class="field"><span>E-mail</span><input type="email" autocomplete="username" data-bind="merchant.login.email" value="${esc(m.login.email)}" required></label>
      <label class="field"><span>Mot de passe</span><input type="password" autocomplete="current-password" data-bind="merchant.login.password" value="${esc(m.login.password)}" required></label>
      <button class="btn" type="submit" ${m.busy ? 'disabled' : ''}>${m.busy ? 'Connexion…' : 'Se connecter'}</button>
      <div class="alert info" style="margin-top:14px">Compte de démonstration pré-rempli : <b>${esc(DEMO.email)}</b></div>
      <button class="btn ghost" type="button" data-action="go" data-screen="register">Créer mon compte commerçant</button>
    </form></div>`;
}

function registerScreen() {
  const m = M(); const r = m.register;
  const f = (key, label, type = 'text', extra = '') => `<label class="field"><span>${label}</span><input type="${type}" data-bind="merchant.register.${key}" value="${esc(r[key])}" ${extra}></label>`;
  return `<div class="screen"><div class="app-header"><button class="icon-btn" data-action="go" data-screen="login" aria-label="Retour">${ICON.back}</button><div style="flex:1"><h1>Inscription</h1><p>Votre activité en 1 minute</p></div></div>
    <form class="screen-pad" data-submit="merchantRegister">
      ${errorBox(m.error)}
      ${f('businessName', 'Nom de votre commerce', 'text', 'required placeholder="Ex. Boutique Akwaba"')}
      <label class="field"><span>Activité</span><select data-bind="merchant.register.category">${CATEGORIES.map((c) => `<option ${c === r.category ? 'selected' : ''}>${c}</option>`).join('')}</select></label>
      ${f('city', 'Ville')}
      ${f('fullName', 'Votre nom complet', 'text', 'required')}
      ${f('phone', 'Téléphone (8 chiffres)', 'tel', 'required placeholder="90123456" inputmode="numeric"')}
      ${f('email', 'E-mail', 'email', 'required autocomplete="username"')}
      ${f('password', 'Mot de passe (8+ car., majuscule, chiffre)', 'password', 'required autocomplete="new-password"')}
      <button class="btn action" type="submit" ${m.busy ? 'disabled' : ''}>Créer mon compte</button>
    </form></div>`;
}

function header(title, subtitle, back) {
  const n = M().notifications.unread;
  return `<div class="app-header">
      ${back ? `<button class="icon-btn" data-action="go" data-screen="${back}" aria-label="Retour">${ICON.back}</button>` : ''}
      <div style="flex:1"><h1>${esc(title)}</h1>${subtitle ? `<p>${esc(subtitle)}</p>` : ''}</div>
      <button class="icon-btn" data-action="go" data-screen="notifications" aria-label="Notifications (${n} non lues)">${ICON.bell}${n ? `<span class="badge">${n}</span>` : ''}</button>
    </div>`;
}

function homeScreen() {
  const m = M(); const d = m.dashboard; const p = m.profile || {};
  const st = (d && d.requestsByStatus) || {};
  const days = (d && d.last7Days) || [];
  const max = Math.max(1, ...days.map((x) => x.amount));
  const dayName = (iso) => new Date(`${iso}T12:00:00`).toLocaleDateString('fr-FR', { weekday: 'short' }).replace('.', '');
  return `${header(p.businessName || 'Mon commerce', `Code marchand ${p.merchantCode || ''}`)}
    <div class="kpi-hero"><div class="label">Encaissé aujourd’hui</div>
      <div class="value">${fcfa(d ? d.confirmedToday : 0)}</div>
      <div class="sub">Total confirmé : <b>${fcfa(d ? d.confirmedTotal : 0)}</b> · ${d ? d.transactionCount : 0} paiement(s)</div></div>
    <div class="kpis">
      <div class="kpi ok"><div class="k">Payés</div><div class="v">${st.SUCCEEDED || 0}</div></div>
      <div class="kpi wait"><div class="k">En attente</div><div class="v">${st.PENDING || 0}</div></div>
      <div class="kpi ko"><div class="k">Échoués / expirés</div><div class="v">${(st.FAILED || 0) + (st.EXPIRED || 0)}</div></div>
    </div>
    <div class="screen-pad stack">
      <button class="btn action" data-action="newPayment">${ICON.qr.replace('<svg', '<svg width="20" height="20"')} Encaisser un paiement</button>
      ${p.status === 'SUSPENDED' ? '<div class="alert error">Votre compte est suspendu : les encaissements sont bloqués.</div>' : ''}
      <div class="card"><h3>7 derniers jours</h3>
        <div class="chart" role="img" aria-label="Encaissements des 7 derniers jours">
          ${days.map((x, i) => `<div class="bar-wrap" title="${esc(fcfa(x.amount))}"><div class="bar ${i === days.length - 1 ? 'today' : ''}" style="height:${Math.round((x.amount / max) * 85)}%"></div><span class="d">${esc(dayName(x.date))}</span></div>`).join('')}
        </div></div>
      <div class="card"><h3>Derniers paiements reçus</h3>
        ${d && d.latestTransactions.length ? `<ul class="list">${d.latestTransactions.map((t) => `
          <li><button class="row" data-action="openReceipt" data-id="${esc(t.paymentRequestId)}"><div class="main"><div class="t">${esc(t.reference)}</div><div class="s">${esc(dateTime(t.confirmedAt))} · ${esc(t.payerAliasMasked || '')}</div></div><div class="amt" style="color:var(--green-600)">+${fcfa(t.amount)}</div></button></li>`).join('')}</ul>`
          : '<div class="empty">Aucun paiement pour l’instant.<br>Touchez « Encaisser » pour commencer.</div>'}
      </div>
    </div>`;
}

function collectScreen() {
  const m = M();
  const amount = Number(m.amount || 0);
  const keys = ['1', '2', '3', '4', '5', '6', '7', '8', '9', 'clear', '0', 'del'];
  return `${header('Encaisser', 'Saisissez le montant à encaisser', 'home')}
    <div class="screen-pad">
      ${errorBox(m.error)}
      <div class="amount-display" aria-live="polite"><div class="v">${nf.format(amount)} <small>FCFA</small></div></div>
      <div class="quick">${[500, 1000, 2500, 5000].map((v) => `<button data-action="quick" data-amount="${v}">${nf.format(v)}</button>`).join('')}</div>
      <div class="keypad">${keys.map((k) => `<button data-action="key" data-key="${k}" aria-label="${k === 'del' ? 'Effacer' : k === 'clear' ? 'Tout effacer' : k}">${k === 'del' ? '⌫' : k === 'clear' ? 'C' : k}</button>`).join('')}</div>
      <label class="field" style="margin-top:14px"><span>Libellé (facultatif)</span><input data-bind="merchant.description" maxlength="140" value="${esc(m.description)}" placeholder="Ex. 2 pagnes, table 4…"></label>
      <label class="field"><span>Validité du QR</span><select data-bind="merchant.ttl">
        ${[[60, '1 minute (démo expiration)'], [300, '5 minutes'], [600, '10 minutes'], [1800, '30 minutes']].map(([v, l]) => `<option value="${v}" ${Number(m.ttl) === v ? 'selected' : ''}>${l}</option>`).join('')}
      </select></label>
      <button class="btn action" data-action="createPayment" ${!amount || m.busy ? 'disabled' : ''}>${m.busy ? 'Préparation…' : `Générer le QR de ${fcfa(amount)}`}</button>
    </div>`;
}

function qrScreen() {
  const m = M(); const pr = m.current;
  return `${header('Faites scanner', 'Le client scanne avec son application', 'home')}
    <div class="screen-pad">
      <div class="card qr-card">
        <img src="${esc(pr.qrImage)}" alt="QR Code de paiement ${esc(pr.reference)}">
        <div class="qr-amount">${fcfa(pr.amount)}</div>
        ${pr.description ? `<div class="qr-meta">${esc(pr.description)}</div>` : ''}
        <div class="qr-meta">Réf. ${esc(pr.reference)}</div>
        <div class="countdown" data-countdown="${esc(pr.expiresAt)}">⏱ <span>--:--</span></div>
        <div class="waiting"><span class="spinner" aria-hidden="true"></span>En attente du paiement…</div>
      </div>
      <div class="stack" style="margin-top:12px">
        <div class="alert info">Le statut se met à jour automatiquement. Seule la confirmation du PSP déclenche « Payé ».</div>
        <button class="btn danger" data-action="cancelPayment" ${m.busy ? 'disabled' : ''}>Annuler la demande</button>
      </div>
    </div>`;
}

function resultScreen() {
  const m = M(); const pr = m.current;
  if (!pr) return homeScreen();
  if (pr.status === 'SUCCEEDED') {
    return `<div class="result ok"><div class="icon">${ICON.check}</div><h2>Paiement reçu</h2><div class="big">${fcfa(pr.amount)}</div>
      <p>Réf. ${esc(pr.reference)} · ${esc(time(pr.completedAt))}</p><p>Confirmé par le prestataire de paiement.</p></div>
      <div class="screen-pad stack"><button class="btn success" data-action="openCurrentReceipt">Voir le reçu</button>
      <button class="btn ghost" data-action="newPayment">Nouvel encaissement</button></div>`;
  }
  const msg = { FAILED: ['Paiement non abouti', pr.failureReason || 'Le paiement a été refusé.'], EXPIRED: ['QR Code expiré', 'Le client n’a pas payé à temps. Générez un nouveau QR.'], CANCELLED: ['Demande annulée', 'Aucun montant n’a été encaissé.'] }[pr.status] || ['Statut', pr.status];
  return `<div class="result ko"><div class="icon">${ICON.alert}</div><h2>${esc(msg[0])}</h2><div class="big">${fcfa(pr.amount)}</div><p>${esc(msg[1])}</p></div>
    <div class="screen-pad stack"><button class="btn action" data-action="newPayment">Réessayer</button><button class="btn ghost" data-action="go" data-screen="home">Retour à l’accueil</button></div>`;
}

function historyScreen() {
  const m = M();
  const filters = [['', 'Tous'], ['SUCCEEDED', 'Payés'], ['PENDING', 'En attente'], ['FAILED', 'Échoués'], ['EXPIRED', 'Expirés'], ['CANCELLED', 'Annulés']];
  return `${header('Historique', 'Toutes vos demandes de paiement')}
    <div class="screen-pad">
      <div class="filters">${filters.map(([v, l]) => `<button data-action="filter" data-status="${v}" aria-pressed="${m.historyFilter === v}">${l}</button>`).join('')}</div>
      ${errorBox(m.error)}
      <div class="card">${m.history.length ? `<ul class="list">${m.history.map((p) => `
        <li>${p.receiptAvailable ? `<button class="row" data-action="openReceipt" data-id="${esc(p.id)}">` : ''}
          <div class="main"><div class="t">${fcfa(p.amount)}</div><div class="s">${esc(p.reference)} · ${esc(dateTime(p.createdAt))}${p.description ? ` · ${esc(p.description)}` : ''}</div></div>
          ${chip(p.status)}${p.receiptAvailable ? '</button>' : ''}</li>`).join('')}</ul>` : `<div class="empty">${m.busy ? 'Chargement…' : 'Aucune demande.'}</div>`}</div>
    </div>`;
}

function receiptScreen() {
  const r = M().receipt;
  if (!r) return historyScreen();
  return `${header('Reçu de paiement', r.receiptNumber, 'history')}
    <div class="screen-pad stack">
      <div class="receipt">
        <div class="head"><div class="m">${esc(r.merchantName)}</div><div class="qr-meta">${esc(r.merchantCode)} · ${esc(r.merchantCity || '')} · ${esc(r.merchantPhone)}</div><span class="paid">${esc(r.status)}</span></div>
        <div class="amount">${fcfa(r.amount)}</div>
        <dl>
          <dt>Reçu n°</dt><dd>${esc(r.receiptNumber)}</dd>
          <dt>Référence</dt><dd>${esc(r.paymentReference)}</dd>
          <dt>Date</dt><dd>${esc(dateTime(r.paidAt))}</dd>
          ${r.description ? `<dt>Libellé</dt><dd>${esc(r.description)}</dd>` : ''}
          <dt>Payeur</dt><dd>${esc(r.payerAliasMasked || '—')}</dd>
          <dt>Prestataire</dt><dd>${esc(r.provider)}</dd>
          <dt>Transaction PSP</dt><dd class="mono">${esc(r.pspTransactionId)}</dd>
          <dt>Frais</dt><dd>${fcfa(r.feeAmount)}</dd>
        </dl>
        <div class="foot">Reçu généré par MerchantPay — POC. Paiement confirmé par le prestataire de paiement (environnement simulé).</div>
      </div>
      <button class="btn" data-action="printReceipt">Télécharger / imprimer (PDF)</button>
    </div>`;
}

function notificationsScreen() {
  const n = M().notifications;
  return `${header('Notifications', '', 'home')}
    <div class="screen-pad"><div class="card">${n.items.length ? `<ul class="list">${n.items.map((x) => `
      <li><div class="main"><div class="t">${esc(x.title)}</div><div class="s" style="white-space:normal">${esc(x.message)}</div><div class="s">${esc(dateTime(x.createdAt))}</div></div>
      ${x.type === 'PAYMENT_RECEIVED' ? chip('SUCCEEDED') : chip('FAILED')}</li>`).join('')}</ul>` : '<div class="empty">Aucune notification.</div>'}</div></div>`;
}

function profileScreen() {
  const p = M().profile || {}; const u = M().user || {};
  const row = (k, v) => `<div class="kv"><span>${k}</span><span>${esc(v || '—')}</span></div>`;
  return `${header('Profil', 'Informations professionnelles')}
    <div class="screen-pad stack">
      <div class="card"><div class="verify-merchant" style="margin-bottom:10px"><div class="avatar">${esc(initials(p.businessName))}</div><div><div class="t" style="font-weight:800">${esc(p.businessName)}</div>${chip(p.status)}</div></div>
        ${row('Code marchand', p.merchantCode)}${row('Activité', p.category)}${row('Téléphone', p.phone)}${row('Ville', p.city)}${row('Responsable', u.fullName)}${row('E-mail', u.email)}</div>
      <button class="btn ghost" data-action="merchantLogout">Se déconnecter</button>
    </div>`;
}

// ============================================================================ Écrans — client et PSP

function customerScreen() {
  const c = C();
  if (c.screen === 'verify') return verifyScreen();
  if (c.screen === 'psp') return pspScreen();
  if (c.screen === 'done') return pspDoneScreen();
  const qrShown = M().screen === 'qr' && M().current;
  return `<div class="screen">
    <div class="scanner"><p>Placez le QR Code du commerçant dans le cadre</p></div>
    <div class="screen-pad stack" style="padding-top:0">
      ${errorBox(c.error)}
      <button class="btn success" data-action="scan" ${c.busy ? 'disabled' : ''}>${qrShown ? 'Scanner le QR affiché par le commerçant' : 'Scanner'}</button>
      <label class="field"><span>…ou saisir la référence imprimée</span><input data-bind="customer.manualRef" value="${esc(c.manualRef)}" placeholder="MP-261217-XXXXXX"></label>
      <div class="alert info">Simulation : le scan lit le QR affiché sur le téléphone de gauche.</div>
    </div></div>`;
}

function verifyScreen() {
  const c = C(); const v = c.view;
  const payable = v.status === 'PENDING';
  return `<div class="screen"><div class="screen-pad stack">
    ${errorBox(c.error)}
    <h2 style="margin:4px 0 0;font-size:18px">Vérifiez avant de payer</h2>
    <div class="card"><div class="verify-merchant"><div class="avatar">${esc(initials(v.merchantName))}</div>
      <div><div style="font-weight:800">${esc(v.merchantName)}</div><div class="verified">${ICON.shield} Marchand enregistré · ${esc(v.merchantCode)}</div><div class="qr-meta">${esc(v.category)} · ${esc(v.city || '')}</div></div></div>
      <div class="verify-amount"><div class="v">${fcfa(v.amount)}</div>${v.description ? `<div class="qr-meta">${esc(v.description)}</div>` : ''}</div>
      <div class="kv"><span>Référence</span><span>${esc(v.reference)}</span></div>
      <div class="kv"><span>Statut</span><span>${chip(v.status)}</span></div>
      ${payable ? `<div class="kv"><span>Valable encore</span><span data-countdown="${esc(v.expiresAt)}"><span>--:--</span></span></div>` : ''}
    </div>
    ${payable ? `<button class="btn success" data-action="customerContinue" ${c.busy ? 'disabled' : ''}>Payer ${fcfa(v.amount)}</button>`
      : `<div class="alert error">Ce QR Code n’est plus payable (${esc(STATUS_LABEL[v.status])}).</div>`}
    <button class="btn ghost" data-action="customerReset">Annuler</button>
  </div></div>`;
}

function pspScreen() {
  const c = C(); const p = c.psp;
  const keys = ['1', '2', '3', '4', '5', '6', '7', '8', '9', '', '0', 'del'];
  return `<div class="screen">
    <div class="psp-head"><div class="n">Prestataire de paiement · Sandbox</div><div class="s">${ICON.shield} Page sécurisée du PSP (simulée)</div></div>
    <div class="screen-pad stack">
      ${errorBox(c.error)}
      <div class="card"><div class="kv"><span>Bénéficiaire</span><span>${esc(p.merchantName)}</span></div>
        <div class="kv"><span>Montant</span><span style="font-size:18px">${fcfa(p.amount)}</span></div>
        <div class="kv"><span>Réf. PSP</span><span class="mono">${esc(p.pspReference)}</span></div></div>
      <label class="field"><span>Votre compte (alias téléphone)</span><input data-bind="customer.alias" value="${esc(c.alias)}" inputmode="tel"></label>
      <div style="text-align:center;font-size:13px;font-weight:600">Code secret</div>
      <div class="pin" aria-label="${c.pin.length} chiffre(s) saisi(s)">${[0, 1, 2, 3].map((i) => `<span class="${i < c.pin.length ? 'on' : ''}"></span>`).join('')}</div>
      <div class="keypad">${keys.map((k) => (k ? `<button data-action="pinKey" data-key="${k}" aria-label="${k === 'del' ? 'Effacer' : k}">${k === 'del' ? '⌫' : k}</button>` : '<span></span>')).join('')}</div>
      <button class="btn success" data-action="pspPay" data-outcome="SUCCEEDED" ${c.busy ? 'disabled' : ''}>Confirmer le paiement</button>
      <div class="demo-box"><div class="t">Contrôles de démonstration</div>
        <button class="btn small danger" data-action="pspPay" data-outcome="FAILED">Simuler un refus (solde insuffisant)</button>
        <label class="check"><input type="checkbox" data-action="toggleNotify" ${c.notify ? 'checked' : ''}> Le PSP envoie sa notification (décocher = notification perdue)</label>
      </div>
      <div class="qr-meta" style="text-align:center">Le code secret reste sur la page du PSP : il n’est jamais transmis à MerchantPay.</div>
    </div></div>`;
}

function pspDoneScreen() {
  const p = C().psp;
  const ok = p.status === 'SUCCEEDED';
  return `<div class="screen"><div class="result ${ok ? 'ok' : 'ko'}"><div class="icon">${ok ? ICON.check : ICON.alert}</div>
    <h2>${ok ? 'Paiement effectué' : 'Paiement refusé'}</h2><div class="big">${fcfa(p.amount)}</div>
    <p>${ok ? `Payé à ${esc(p.merchantName)}` : 'Aucun montant n’a été débité.'}</p></div>
    <div class="screen-pad stack"><button class="btn ghost" data-action="customerReset">Terminer</button></div></div>`;
}

// ============================================================================ Coulisses et administration

function backstage() {
  const titleTag = { api: 'API', psp: 'PSP', ok: 'OK', warn: 'ALERTE', err: 'REJET' };
  return `<section class="backstage" aria-label="Coulisses techniques">
    <header><h2>Coulisses du backend</h2><p>Ce que fait MerchantPay en temps réel : appels API, PSP, notifications signées, contrôles de sécurité.</p></header>
    <div class="tools">
      <button class="btn small ghost" data-action="replay" title="Renvoie la même notification (même eventId)">Rejouer la notification</button>
      <button class="btn small ghost" data-action="forged" title="Notification signée avec une mauvaise clé">Notification falsifiée</button>
      <label class="switch" style="color:var(--gray-600)"><input type="checkbox" data-action="togglePspDown" ${state.pspDown ? 'checked' : ''}> Panne PSP</label>
      <button class="btn small ghost" data-action="clearLogs">Effacer</button>
    </div>
    <ul class="timeline">${state.logs.length ? state.logs.map((l) => `<li><time>${esc(time(l.at))}</time><div><div class="ev-title"><span class="tag ${esc(l.tag)}">${titleTag[l.tag] || ''}</span>${esc(l.title)}</div>${l.detail ? `<div class="ev-detail">${esc(l.detail)}</div>` : ''}</div></li>`).join('')
      : '<li><time></time><div class="ev-detail">Connectez-vous côté commerçant puis encaissez un paiement : chaque étape apparaîtra ici.</div></li>'}</ul>
  </section>`;
}

function adminView() {
  const a = A();
  if (!a.token) {
    return `<div class="admin"><form class="card login-panel" data-submit="adminLogin"><h2 style="margin-top:0">Console d’administration</h2>
      ${errorBox(a.error)}
      <label class="field"><span>E-mail</span><input type="email" data-bind="admin.login.email" value="${esc(a.login.email)}" autocomplete="username"></label>
      <label class="field"><span>Mot de passe</span><input type="password" data-bind="admin.login.password" value="${esc(a.login.password)}" autocomplete="current-password"></label>
      <button class="btn" type="submit" ${a.busy ? 'disabled' : ''}>Se connecter</button>
      <div class="alert info" style="margin-top:12px">Compte administrateur de démonstration pré-rempli.</div></form></div>`;
  }
  const o = a.overview || { requestsByStatus: {} };
  const s = o.requestsByStatus || {};
  const tabs = [['payments', 'Transactions'], ['merchants', 'Marchands'], ['events', 'Notifications PSP'], ['audit', 'Journal d’audit'], ['pispi', 'Connexion PI-SPI']];
  const merchantName = (id) => (a.merchants.find((m) => m.id === id) || {}).businessName || id;
  let table = '';
  if (a.tab === 'payments') {
    table = `<table><thead><tr><th>Référence</th><th>Marchand</th><th>Statut</th><th style="text-align:right">Montant</th><th>Réf. PSP</th><th>Créée</th><th>Motif</th></tr></thead><tbody>
      ${a.payments.map((p) => `<tr><td class="mono">${esc(p.reference)}</td><td>${esc(merchantName(p.merchantId))}</td><td>${chip(p.status)}</td><td class="num">${fcfa(p.amount)}</td><td class="mono">${esc(p.pspReference || '—')}</td><td>${esc(dateTime(p.createdAt))}</td><td>${esc(p.failureReason || '')}</td></tr>`).join('')}</tbody></table>`;
  } else if (a.tab === 'merchants') {
    table = `<table><thead><tr><th>Commerce</th><th>Code</th><th>Activité</th><th>Ville</th><th>Téléphone</th><th>Statut</th><th></th></tr></thead><tbody>
      ${a.merchants.map((m) => `<tr><td><b>${esc(m.businessName)}</b></td><td class="mono">${esc(m.merchantCode)}</td><td>${esc(m.category)}</td><td>${esc(m.city || '')}</td><td>${esc(m.phone)}</td><td>${chip(m.status)}</td>
        <td>${m.status === 'ACTIVE' ? `<button class="btn small danger" data-action="adminSetStatus" data-id="${esc(m.id)}" data-status="SUSPENDED">Suspendre</button>` : `<button class="btn small success" data-action="adminSetStatus" data-id="${esc(m.id)}" data-status="ACTIVE">Réactiver</button>`}</td></tr>`).join('')}</tbody></table>`;
  } else if (a.tab === 'events') {
    table = `<table><thead><tr><th>Reçue</th><th>Event ID</th><th>Réf. PSP</th><th>Traitement</th><th>Détail</th></tr></thead><tbody>
      ${a.events.map((e) => `<tr><td>${esc(dateTime(e.receivedAt))}</td><td class="mono">${esc(e.eventId)}</td><td class="mono">${esc(e.pspReference)}</td><td><span class="chip ${e.processing === 'PROCESSED' ? 'SUCCEEDED' : 'FAILED'}">${esc(e.processing)}</span></td><td>${esc(e.detail || '')}</td></tr>`).join('')}</tbody></table>
      <p class="qr-meta">Les notifications rejetées (signature invalide) n’entrent pas ici : elles figurent dans le journal d’audit (WEBHOOK_REJECTED).</p>`;
  } else if (a.tab === 'pispi') {
    const p = a.pispi;
    if (a.pispiBusy && !p) table = '<p>Connexion au sandbox PI-SPI…</p>';
    else if (!p) table = '<p>Aucun test effectué.</p>';
    else {
      const ok = p.tokenObtained && p.probes.every((r) => r.httpStatus === 200);
      table = `<div class="alert ${ok ? 'info' : 'error'}"><b>${ok ? 'Connecté au sandbox PI-SPI (BCEAO)' : esc(p.error || 'Connexion partielle')}</b></div>
      <table><tbody>
        <tr><th>Serveur de jetons</th><td class="mono">${esc(p.tokenUrl || '—')}</td></tr>
        <tr><th>API Business</th><td class="mono">${esc(p.apiBaseUrl || '—')}</td></tr>
        <tr><th>Jeton OAuth2</th><td>${p.tokenObtained ? `obtenu · valable ${Math.round((p.tokenExpiresInSeconds || 0) / 3600)} h · ${p.scopes.length} autorisations` : 'non obtenu'}</td></tr>
        <tr><th>Testé le</th><td>${esc(dateTime(p.checkedAt))}</td></tr>
      </tbody></table>
      <table style="margin-top:12px"><thead><tr><th>Appel (lecture seule)</th><th>HTTP</th><th style="text-align:right">Éléments</th><th style="text-align:right">Durée</th><th>Détail</th></tr></thead><tbody>
        ${p.probes.map((r) => `<tr><td class="mono">GET ${esc(r.path)}</td><td><span class="chip ${r.httpStatus === 200 ? 'SUCCEEDED' : 'FAILED'}">${r.httpStatus || 'réseau'}</span></td><td class="num">${r.total ?? '—'}</td><td class="num">${r.latencyMs} ms</td><td>${esc(r.error || '')}</td></tr>`).join('')}
      </tbody></table>
      ${p.scopes.length ? `<p class="qr-meta">Autorisations : ${p.scopes.map(esc).join(' · ')}</p>` : ''}`;
    }
    table += `<p style="margin-top:12px"><button class="btn small" data-action="pispiCheck" ${a.pispiBusy ? 'disabled' : ''}>Tester la connexion</button></p>
      <p class="qr-meta">Les clés restent sur le serveur (variables d’environnement). Aucun secret n’est transmis au navigateur.</p>`;
  } else {
    table = `<table><thead><tr><th>Date</th><th>Acteur</th><th>Action</th><th>Objet</th><th>Détails</th><th>IP</th></tr></thead><tbody>
      ${a.audit.map((l) => `<tr><td>${esc(dateTime(l.createdAt))}</td><td>${esc(l.actorLabel)}</td><td class="mono" style="color:${/REJECTED|FAILED|ANOMALY/.test(l.action) ? 'var(--red-600)' : 'inherit'}">${esc(l.action)}</td><td class="mono">${esc(l.entityType || '')}</td><td>${esc(l.details || '')}</td><td class="mono">${esc(l.ipAddress || '')}</td></tr>`).join('')}</tbody></table>`;
  }
  return `<div class="admin">
    ${errorBox(a.error)}
    <div class="admin-kpis">
      <div class="card"><h3>Marchands actifs</h3><div class="v">${o.activeMerchants ?? 0} / ${o.merchants ?? 0}</div></div>
      <div class="card"><h3>Volume confirmé</h3><div class="v">${fcfa(o.confirmedTotal)}</div></div>
      <div class="card"><h3>Paiements réussis</h3><div class="v" style="color:var(--green-600)">${s.SUCCEEDED || 0}</div></div>
      <div class="card"><h3>Échoués / expirés</h3><div class="v" style="color:var(--orange-600)">${(s.FAILED || 0) + (s.EXPIRED || 0)}</div></div>
    </div>
    <div class="admin-tabs">${tabs.map(([id, l]) => `<button data-action="adminTab" data-tab="${id}" ${a.tab === id ? 'aria-current="page"' : ''}>${l}</button>`).join('')}
      <span style="flex:1"></span><button class="btn small ghost" data-action="adminRefresh">Actualiser</button><button class="btn small ghost" data-action="adminLogout">Déconnexion</button></div>
    <div class="card" style="overflow-x:auto">${table}</div>
  </div>`;
}

// ============================================================================ Rendu

const statusBar = () => `<div class="phone-status"><span>${new Date().toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' })}</span><span>4G ▮▮▮</span></div>`;

function layout() {
  const nav = (id, label) => `<button data-action="view" data-view="${id}" ${state.view === id ? 'aria-current="page"' : ''}>${label}</button>`;
  const top = `<header class="topbar"><div class="brand"><div class="brand-mark">M</div><div>MerchantPay<small>Simulateur du POC</small></div></div>
    <nav aria-label="Vues">${nav('demo', 'Démonstration')}${nav('admin', 'Console admin')}</nav><span class="spacer"></span>
    <a href="/swagger-ui.html" target="_blank" rel="noopener" style="color:#c7d4e8;font-size:13px;font-weight:600">API (Swagger)</a>
    <span class="sim-badge" title="L'API PI-SPI réelle n'est pas encore intégrée">PSP simulé · aucune transaction réelle</span></header>`;
  let body;
  if (state.view === 'admin') body = adminView();
  else if (state.view === 'customer-only') {
    body = `<div class="stage" style="grid-template-columns:400px;justify-content:center"><div><div class="device-label"><span class="dot client"></span>Client</div>
      <div class="phone client ${C().screen === 'psp' ? 'psp' : ''}">${statusBar()}${customerScreen()}</div></div></div>`;
  } else {
    body = `<main class="stage">
      <div><div class="device-label"><span class="dot"></span>Téléphone du commerçant</div><div class="phone">${statusBar()}${merchantScreen()}</div></div>
      <div><div class="device-label"><span class="dot client"></span>Téléphone du client</div><div class="phone client ${C().screen === 'psp' ? 'psp' : ''}">${statusBar()}${customerScreen()}</div></div>
      ${backstage()}
    </main>`;
  }
  const toasts = `<div class="toasts" role="status">${state.toasts.map((t) => `<div class="toast ${esc(t.kind)}">${esc(t.message)}</div>`).join('')}</div>`;
  return top + body + toasts;
}

const root = document.getElementById('app');

function render() {
  // Conserve le focus et le curseur des champs de saisie à travers les rendus.
  const active = document.activeElement;
  const bind = active && active.dataset ? active.dataset.bind : null;
  const caret = bind && typeof active.selectionStart === 'number' ? [active.selectionStart, active.selectionEnd] : null;
  const scrolls = [...root.querySelectorAll('.screen, .timeline')].map((el) => el.scrollTop);

  root.innerHTML = layout();

  [...root.querySelectorAll('.screen, .timeline')].forEach((el, i) => { if (scrolls[i] != null) el.scrollTop = scrolls[i]; });
  if (bind) {
    const el = root.querySelector(`[data-bind="${bind}"]`);
    if (el) { el.focus(); if (caret && el.setSelectionRange) { try { el.setSelectionRange(caret[0], caret[1]); } catch { /* type non compatible */ } } }
  }
  tickCountdowns();
}

function tickCountdowns() {
  root.querySelectorAll('[data-countdown]').forEach((el) => {
    const left = Math.max(0, Math.floor((new Date(el.dataset.countdown) - Date.now()) / 1000));
    const span = el.querySelector('span') || el;
    span.textContent = `${String(Math.floor(left / 60)).padStart(2, '0')}:${String(left % 60).padStart(2, '0')}`;
    el.classList.toggle('low', left < 60);
  });
}
setInterval(tickCountdowns, 1000);

// ============================================================================ Événements (délégation)

function setPath(path, value) {
  const keys = path.split('.');
  let o = state;
  keys.slice(0, -1).forEach((k) => { o = o[k]; });
  o[keys[keys.length - 1]] = value;
}

root.addEventListener('input', (e) => {
  const el = e.target;
  if (el.dataset.bind) setPath(el.dataset.bind, el.value); // pas de rendu : évite de perturber la saisie
});
root.addEventListener('change', (e) => {
  const el = e.target;
  if (el.dataset.bind) { setPath(el.dataset.bind, el.value); update(); }
  if (el.dataset.action && el.type === 'checkbox') actions[el.dataset.action](el);
});
root.addEventListener('click', (e) => {
  const el = e.target.closest('[data-action]');
  if (!el || el.type === 'checkbox' || el.disabled) return;
  e.preventDefault();
  const fn = actions[el.dataset.action];
  if (fn) fn(el);
});
root.addEventListener('submit', (e) => {
  const form = e.target.closest('[data-submit]');
  if (!form) return;
  e.preventDefault();
  actions[form.dataset.submit]();
});

// ============================================================================ Démarrage

function route() {
  const m = location.hash.match(/^#\/(pay|psp)\/([A-Za-z0-9-]+)/);
  if (!m) return;
  state.view = 'customer-only';
  // Arrivée directe depuis un QR scanné par un vrai téléphone (même réseau que le serveur).
  if (m[1] === 'pay') customerCall(() => scanReference(m[2]));
  else customerCall(async () => { const psp = await api('GET', `/psp-sim/sessions/${m[2]}`); update((s) => { s.customer.psp = psp; s.customer.screen = 'psp'; }); });
}

route();
if (state.merchant.token) {
  state.merchant.screen = 'home';
  refreshMerchantData();
}
api('GET', '/psp-sim/config', { quiet: true }).then((c) => update((s) => { s.pspDown = c.unavailable; })).catch(() => {});
// Notifications commerçant : rafraîchissement périodique léger.
setInterval(() => { if (M().token && state.view === 'demo' && !pollTimer) refreshMerchantData(); }, 8000);
render();
