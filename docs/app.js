// Pole Correctness Report System — GitHub Pages PWG & Admin Portal Client
// Connects directly to the user's deployed Google Apps Script Web App JSON API.

const APPS_SCRIPT_API_URL = 'https://script.google.com/macros/s/AKfycbwK0yBhXR1h6BAMHEu8stk75g1JVggzZ8t7lYOkBIFJXizsmZ0H7kSSjy47Sj22PxiIYA/exec';

const ALL_MODULES = [
  { id: 'DASHBOARD', label: 'Command Overview' },
  { id: 'PWG_PROJECTS', label: 'PWG Project & PCA Setup' },
  { id: 'PCO_FIELD_UPDATES', label: 'PCO Field Inspection' },
  { id: 'CAMERA_DRIVE_UPLOAD', label: 'Camera & Drive Upload' },
  { id: 'ISSUE_MONITORING', label: 'Issue Monitoring' },
  { id: 'FINAL_INSPECTION', label: 'Final Inspection Report' },
  { id: 'ACCOUNT_MANAGEMENT', label: 'Admin Accounts & Access' }
];

const ROLE_DEFAULTS = {
  ADMIN: ALL_MODULES.map(m => m.id),
  PWG_ENGINEER: ['DASHBOARD', 'PWG_PROJECTS', 'ISSUE_MONITORING', 'FINAL_INSPECTION'],
  PCO_INSPECTOR: ['DASHBOARD', 'PCO_FIELD_UPDATES', 'CAMERA_DRIVE_UPLOAD', 'ISSUE_MONITORING', 'FINAL_INSPECTION'],
  VIEWER: ['DASHBOARD', 'ISSUE_MONITORING', 'FINAL_INSPECTION']
};

// Keep session token strictly in memory (never stored in localStorage/sessionStorage)
let sessionToken = null;
let needsSetup = false;
let workspace = null;
let currentIssueFilter = 'ALL';

function syncThemeUi() {
  const isDark = document.documentElement.getAttribute('data-theme') === 'dark';
  const toggle = document.getElementById('themeToggleInput');
  const label = document.getElementById('themeModeLabel');
  if (toggle) toggle.checked = isDark;
  if (label) label.textContent = isDark ? 'Dark' : 'Light';
}

function toggleThemeMode(isDark) {
  if (isDark) {
    document.documentElement.setAttribute('data-theme', 'dark');
  } else {
    document.documentElement.removeAttribute('data-theme');
  }
  try {
    localStorage.setItem('pcrs_theme', isDark ? 'dark' : 'light');
  } catch (_) {}
  syncThemeUi();
}

function updateLoginDateDisplay() {
  const node = document.getElementById('loginDateText');
  if (!node) return;
  const now = new Date();
  node.textContent = now.toLocaleDateString('en-US', {
    month: 'short',
    day: '2-digit',
    year: 'numeric'
  });
}

function setRibbonCollapsed(collapsed) {
  const ribbon = document.getElementById('mainRibbon');
  const btn = document.getElementById('ribbonCollapseBtn');
  const label = document.getElementById('ribbonCollapseText');
  if (!ribbon) return;
  ribbon.classList.toggle('collapsed', collapsed);
  if (btn) btn.setAttribute('aria-expanded', String(!collapsed));
  if (label) label.textContent = collapsed ? 'Expand' : 'Collapse';
  try {
    localStorage.setItem('pcrs_ribbon_collapsed', collapsed ? '1' : '0');
  } catch (_) {}
}

function toggleRibbonCollapse() {
  const ribbon = document.getElementById('mainRibbon');
  if (!ribbon) return;
  setRibbonCollapsed(!ribbon.classList.contains('collapsed'));
}

function onRibbonTabClick(tab) {
  switchTab(tab);
}

function focusEl(id) {
  const node = document.getElementById(id);
  if (node) {
    node.scrollIntoView({ behavior: 'smooth', block: 'center' });
    node.focus();
  }
}

function setIssueFilter(mode) {
  currentIssueFilter = mode;
  const lbl = document.getElementById('issueFilterLabel');
  if (lbl) {
    lbl.textContent = mode === 'ALL' ? 'Showing: All' : mode === 'OPEN' ? 'Showing: Open & In Review' : 'Showing: Resolved';
  }
  renderIssuesTable();
}

async function callApi(action, payload) {
  const res = await fetch(APPS_SCRIPT_API_URL, {
    method: 'POST',
    headers: { 'Content-Type': 'text/plain;charset=utf-8' },
    body: JSON.stringify({ action, token: sessionToken || '', payload: payload || {} })
  });
  const json = await res.json();
  if (!json.ok) throw new Error(json.error || 'Request failed');
  return json.data;
}

function showToast(msg, isError) {
  const node = document.getElementById('toast');
  node.textContent = msg;
  node.className = 'toast' + (isError ? ' error' : '');
  clearTimeout(window._toastTimer);
  window._toastTimer = setTimeout(() => node.classList.add('hidden'), 4200);
}

function el(tag, attrs, text) {
  const node = document.createElement(tag);
  if (attrs) {
    Object.keys(attrs).forEach(k => {
      if (k === 'className') node.className = attrs[k];
      else if (k === 'onclick') node.onclick = attrs[k];
      else node.setAttribute(k, attrs[k]);
    });
  }
  if (text != null) node.textContent = String(text);
  return node;
}

function safeDriveLink(url, label) {
  if (!url || (!url.startsWith('https://drive.google.com/') && !url.startsWith('https://docs.google.com/'))) {
    return el('span', null, '—');
  }
  return el('a', { href: url, target: '_blank', rel: 'noopener noreferrer' }, label);
}

async function loadApkManifest() {
  try {
    const res = await fetch('version.json?t=' + Date.now());
    if (!res.ok) return;
    const v = await res.json();
    const versionBadge = document.getElementById('loginVersionBadge');
    if (versionBadge && v.versionName) {
      versionBadge.textContent = 'v' + v.versionName + (v.versionCode ? ' (Build ' + v.versionCode + ')' : '');
    }
    const text = `Latest Android Build: v${v.versionName} (Build ${v.versionCode}) • Updated ${v.updatedAt || 'recently'} — ${v.releaseNotes || ''}`;
    const downloadsMeta = document.getElementById('downloadsMeta');
    if (downloadsMeta) downloadsMeta.textContent = text;

    if (v.apkDownloadUrl && v.apkDownloadUrl.startsWith('https://github.com/')) {
      ['apkDownloadTopBtn', 'downloadsApkBtn'].forEach(id => {
        const btn = document.getElementById(id);
        if (btn) {
          btn.href = v.apkDownloadUrl;
          btn.classList.remove('hidden');
        }
      });
    }
  } catch (_) {
    const downloadsMeta = document.getElementById('downloadsMeta');
    if (downloadsMeta) downloadsMeta.textContent = 'Run the Android Release GitHub Action to publish the downloadable APK.';
  }
}

async function init() {
  syncThemeUi();
  updateLoginDateDisplay();
  try {
    if (localStorage.getItem('pcrs_ribbon_collapsed') === '1') {
      setRibbonCollapsed(true);
    }
  } catch (_) {}
  buildModuleCheckboxes();
  loadApkManifest();
  try {
    const status = await callApi('getBootstrapStatus');
    needsSetup = Boolean(status.needsSetup);
    if (needsSetup) {
      document.getElementById('authTitle').textContent = 'Initial Administrator Setup';
      document.getElementById('authSubmitBtn').textContent = 'Create Admin Account';
      document.getElementById('setupFields').classList.remove('hidden');
    }
  } catch (err) {
    showToast('Apps Script backend check failed: ' + err.message + '. Re-deploy Code.gs with doPost enabled.', true);
  }
}

function buildModuleCheckboxes() {
  const wrap = document.getElementById('accModuleChecks');
  wrap.textContent = '';
  ALL_MODULES.forEach(m => {
    const row = el('div', { className: 'checkbox-row' });
    row.appendChild(el('input', { type: 'checkbox', value: m.id, id: 'mod_' + m.id }));
    row.appendChild(el('span', null, m.label));
    wrap.appendChild(row);
  });
  applyRoleDefaultModules();
}

function applyRoleDefaultModules() {
  const role = document.getElementById('accRole').value;
  const defs = ROLE_DEFAULTS[role] || [];
  ALL_MODULES.forEach(m => {
    const cb = document.getElementById('mod_' + m.id);
    if (cb) {
      cb.checked = defs.includes(m.id);
      cb.disabled = role === 'ADMIN';
    }
  });
}

async function handleAuthSubmit() {
  const username = document.getElementById('authUsername').value.trim();
  const password = document.getElementById('authPassword').value;
  try {
    const res = needsSetup
      ? await callApi('createInitialAdmin', {
          fullName: document.getElementById('setupFullName').value.trim(),
          username,
          email: document.getElementById('setupEmail').value.trim(),
          password
        })
      : await callApi('login', { identifier: username, password });

    sessionToken = res.token;
    document.getElementById('authSection').classList.add('hidden');
    document.getElementById('mainRibbon').classList.remove('hidden');
    document.getElementById('headerUserLabel').textContent = `${res.user.fullName} (${res.user.role})`;
    document.getElementById('headerUserLabel').classList.remove('hidden');
    document.getElementById('syncBtn').classList.remove('hidden');
    document.getElementById('logoutBtn').classList.remove('hidden');
    showToast('Signed in as ' + res.user.fullName);
    await refreshWorkspace();
    switchTab('overview');
  } catch (err) {
    showToast(err.message, true);
  }
}

function logout() {
  sessionToken = null;
  workspace = null;
  document.getElementById('authSection').classList.remove('hidden');
  document.getElementById('mainRibbon').classList.add('hidden');
  ['headerUserLabel', 'syncBtn', 'logoutBtn'].forEach(id => document.getElementById(id).classList.add('hidden'));
  ['overview', 'pwg', 'issues', 'report', 'accounts', 'downloads'].forEach(t => {
    document.getElementById('tab-' + t).classList.add('hidden');
  });
  document.getElementById('authPassword').value = '';
}

function switchTab(tab) {
  ['overview', 'pwg', 'issues', 'report', 'accounts', 'downloads'].forEach(t => {
    document.getElementById('tab-' + t).classList.toggle('hidden', t !== tab);
  });
  document.querySelectorAll('.ribbon-tab').forEach(btn => {
    btn.classList.toggle('active', btn.getAttribute('data-tab') === tab);
  });
  document.querySelectorAll('.ribbon-pane').forEach(pane => {
    pane.classList.toggle('hidden', pane.getAttribute('data-ribbon-for') !== tab);
  });
}

async function refreshWorkspace() {
  if (!sessionToken) return;
  try {
    workspace = await callApi('getWorkspace');
    renderAll();
    showToast('Synced live with Google Sheets');
  } catch (err) {
    showToast(err.message, true);
  }
}

function renderAll() {
  if (!workspace) return;
  const u = workspace.currentUser;
  const hasMod = m => u.role === 'ADMIN' || (u.modules || []).includes(m);
  document.querySelector('[data-tab="pwg"]').classList.toggle('hidden', !hasMod('PWG_PROJECTS'));
  document.querySelector('[data-tab="accounts"]').classList.toggle('hidden', !hasMod('ACCOUNT_MANAGEMENT'));

  const sheetUrl = 'https://docs.google.com/spreadsheets/d/' + workspace.spreadsheetId + '/edit';
  const driveUrl = 'https://drive.google.com/drive/folders/' + workspace.driveFolderId;
  document.getElementById('openSheetLink').href = sheetUrl;
  document.getElementById('openDriveLink').href = driveUrl;
  const rSheet = document.getElementById('ribbonSheetLink');
  const rDrive = document.getElementById('ribbonDriveLink');
  if (rSheet) rSheet.href = sheetUrl;
  if (rDrive) rDrive.href = driveUrl;

  renderKpis();
  renderOverviewBatches();
  populateSelects();
  renderPolesTable();
  renderIssuesTable();
  renderReportTable();
  renderAccountsTable();
}

function renderKpis() {
  const grid = document.getElementById('kpiGrid');
  grid.textContent = '';
  const openIssues = workspace.issues.filter(i => i.status !== 'RESOLVED').length;
  const finalDone = workspace.finalInspections.filter(f => f.dateInspected).length;
  [
    ['Project Sites', workspace.projects.length, workspace.batches.length + ' active batches'],
    ['Registered Poles', workspace.poles.length, workspace.fieldUpdates.length + ' PCO updates'],
    ['Open Field Issues', openIssues, workspace.issues.length + ' total reported'],
    ['Final Inspections', finalDone, 'Rev: 2022Jan25']
  ].forEach(([label, val, sub]) => {
    const card = el('div', { className: 'card', style: 'margin-bottom:0;' });
    card.appendChild(el('div', { className: 'kpi-label' }, label));
    card.appendChild(el('div', { className: 'kpi-val mono' }, val));
    card.appendChild(el('div', { className: 'muted' }, sub));
    grid.appendChild(card);
  });
}

function renderOverviewBatches() {
  const tbl = document.getElementById('overviewBatchTable');
  tbl.textContent = '';
  const head = el('tr');
  ['Batch No', 'Site', 'Linked PCAs', 'Assigned PCO', 'Meralco Day 1', 'Poles'].forEach(h => head.appendChild(el('th', null, h)));
  tbl.appendChild(head);
  workspace.batches.forEach(b => {
    const tr = el('tr');
    const count = workspace.poles.filter(p => p.batchId === b.id).length;
    tr.appendChild(el('td', { className: 'mono' }, b.batchNumber));
    tr.appendChild(el('td', null, b.siteCode));
    tr.appendChild(el('td', null, (b.pcaNumbers || []).join(', ')));
    tr.appendChild(el('td', null, b.assignedPcoName || 'Unassigned'));
    tr.appendChild(el('td', null, b.meralcoStartDate || 'Untagged'));
    tr.appendChild(el('td', { className: 'mono' }, count));
    tbl.appendChild(tr);
  });
}

function populateSelects() {
  const fill = (id, items, labelFn) => {
    const sel = document.getElementById(id);
    const prev = sel.value;
    sel.textContent = '';
    items.forEach(item => sel.appendChild(el('option', { value: item.id }, labelFn(item))));
    if (prev && items.some(i => i.id === prev)) sel.value = prev;
  };
  fill('batchSiteSelect', workspace.projects, p => p.siteCode + ' — ' + p.siteName);
  fill('batchPcoSelect', [{ id: '', fullName: 'Unassigned' }].concat(workspace.users.filter(u => u.active)), u => u.fullName);
  fill('poleBatchSelect', workspace.batches, b => b.batchNumber + ' (' + b.siteCode + ')');
  fill('bulkBatchSelect', workspace.batches, b => b.batchNumber + ' (' + b.siteCode + ')');
  fill('reportBatchFilter', [{ id: '', batchNumber: 'All Batches' }].concat(workspace.batches), b => b.batchNumber);
}

function renderPolesTable() {
  const tbl = document.getElementById('polesTable');
  tbl.textContent = '';
  const head = el('tr');
  ['Pole No', 'PCA', 'Location (B/L)', 'Type', 'Guying / Alley / Xfmr', 'Status', 'Ref Photo'].forEach(h => head.appendChild(el('th', null, h)));
  tbl.appendChild(head);
  workspace.poles.forEach(p => {
    const tr = el('tr');
    tr.appendChild(el('td', { className: 'mono' }, p.poleNumber));
    tr.appendChild(el('td', { className: 'mono' }, p.pcaNumber));
    tr.appendChild(el('td', null, p.locationLotB ? (p.locationLotA + ' / ' + p.locationLotB) : p.locationLotA));
    tr.appendChild(el('td', null, p.poleType));
    tr.appendChild(el('td', null, (p.hasGuying === 'true' ? 'Guying' : 'No Guy') + ' • ' + (p.hasAlleyArm === 'true' ? 'Alley' : 'No Alley') + ' • ' + (p.hasTransformer === 'true' ? 'Xfmr' : 'No Xfmr')));
    tr.appendChild(el('td', null, p.overallStatus));
    const tdLink = el('td');
    tdLink.appendChild(safeDriveLink(p.refImageUrl, 'View Drive'));
    tr.appendChild(tdLink);
    tbl.appendChild(tr);
  });
}

function renderIssuesTable() {
  if (!workspace) return;
  const tbl = document.getElementById('issuesTable');
  tbl.textContent = '';
  const head = el('tr');
  ['Pole', 'Severity', 'Issue & Description', 'Status', 'Photo', 'PWG Action'].forEach(h => head.appendChild(el('th', null, h)));
  tbl.appendChild(head);
  const filtered = workspace.issues.filter(i => {
    if (currentIssueFilter === 'OPEN') return i.status !== 'RESOLVED';
    if (currentIssueFilter === 'RESOLVED') return i.status === 'RESOLVED';
    return true;
  });
  filtered.forEach(i => {
    const tr = el('tr');
    tr.appendChild(el('td', { className: 'mono' }, i.poleNumber));
    tr.appendChild(el('td', null, i.severity));
    const descTd = el('td');
    descTd.appendChild(el('div', { style: 'font-weight:700;' }, i.title));
    descTd.appendChild(el('div', { className: 'muted' }, `${i.description} (By ${i.reportedBy}, ${i.reportedAt})`));
    if (i.resolutionNotes) descTd.appendChild(el('div', { style: 'font-size:12px;color:var(--teal);margin-top:4px;' }, 'Resolution: ' + i.resolutionNotes));
    tr.appendChild(descTd);

    const stTd = el('td');
    const pillClass = i.status === 'RESOLVED' ? 'pill pill-done' : i.status === 'IN_REVIEW' ? 'pill pill-review' : 'pill pill-open';
    stTd.appendChild(el('span', { className: pillClass }, i.status));
    tr.appendChild(stTd);

    const phTd = el('td');
    phTd.appendChild(safeDriveLink(i.photoUrl, 'Drive Photo'));
    tr.appendChild(phTd);

    const actTd = el('td');
    if (i.status !== 'RESOLVED') {
      actTd.appendChild(el('button', { className: 'btn btn-sm', onclick: () => resolveIssuePrompt(i.id, i.poleNumber) }, 'Resolve'));
    } else {
      actTd.textContent = i.resolvedBy || 'Done';
    }
    tr.appendChild(actTd);
    tbl.appendChild(tr);
  });
}

function renderReportTable() {
  const batchId = document.getElementById('reportBatchFilter').value;
  const poles = workspace.poles.filter(p => !batchId || p.batchId === batchId);
  const tbl = document.getElementById('finalReportTable');
  tbl.textContent = '';
  const head = el('tr');
  ['No.', 'A-B/L', 'B-B/L', 'Unit A', 'Unit B', 'A: Plate No', 'B: Center', 'C: Outside', 'D: Vertical', 'E: Anchor', 'F: Alley', 'G: Erection', 'H: Inspected', 'Remarks', 'Photo'].forEach(h => head.appendChild(el('th', null, h)));
  tbl.appendChild(head);
  poles.forEach((p, idx) => {
    const rec = workspace.finalInspections.find(f => f.poleId === p.id) || {};
    const tr = el('tr');
    [
      idx + 1, p.locationLotA, p.locationLotB || '—',
      rec.unitConstructedA || '', rec.unitConstructedB || '',
      rec.platePoleNumber || p.poleNumber,
      rec.isCenterBetweenLots || '', rec.isOutsidePropertyLine || '',
      rec.isVertical || '', rec.isAnchorRodCentered || '', rec.isAlleyArmParallel || '',
      rec.poleErectionDate || '', rec.dateInspected || '', rec.remarks || ''
    ].forEach(val => tr.appendChild(el('td', null, val)));
    const phTd = el('td');
    phTd.appendChild(safeDriveLink(rec.photoUrl, 'Drive'));
    tr.appendChild(phTd);
    tbl.appendChild(tr);
  });
}

function renderAccountsTable() {
  const tbl = document.getElementById('accountsTable');
  tbl.textContent = '';
  const head = el('tr');
  ['Name', 'Username', 'Role', 'Status', 'Modules', 'Action'].forEach(h => head.appendChild(el('th', null, h)));
  tbl.appendChild(head);
  workspace.users.forEach(u => {
    const tr = el('tr');
    tr.appendChild(el('td', null, u.fullName));
    tr.appendChild(el('td', { className: 'mono' }, u.username));
    tr.appendChild(el('td', null, u.role));
    tr.appendChild(el('td', null, u.active ? 'Active' : 'Disabled'));
    tr.appendChild(el('td', { style: 'font-size:11px;' }, (u.modules || []).join(', ')));
    const act = el('td');
    act.appendChild(el('button', { className: 'btn btn-outline btn-sm', onclick: () => toggleAccountActive(u) }, u.active ? 'Disable' : 'Enable'));
    tr.appendChild(act);
    tbl.appendChild(tr);
  });
}

async function submitAddSite() {
  try {
    await callApi('addProjectSite', {
      siteCode: document.getElementById('siteCode').value,
      siteName: document.getElementById('siteName').value,
      location: document.getElementById('siteLocation').value
    });
    showToast('Project Site added');
    await refreshWorkspace();
  } catch (e) { showToast(e.message, true); }
}

async function submitAddBatch() {
  try {
    await callApi('addBatch', {
      projectId: document.getElementById('batchSiteSelect').value,
      batchSuffix: document.getElementById('batchSuffix').value,
      pcasRaw: document.getElementById('batchPcas').value,
      assignedPcoId: document.getElementById('batchPcoSelect').value
    });
    showToast('Batch created');
    await refreshWorkspace();
  } catch (e) { showToast(e.message, true); }
}

function submitSavePole() {
  const payload = {
    batchId: document.getElementById('poleBatchSelect').value,
    pcaNumber: document.getElementById('polePca').value,
    poleNumber: document.getElementById('poleNumber').value,
    locationLotA: document.getElementById('poleLotA').value,
    locationLotB: document.getElementById('poleLotB').value,
    poleType: document.getElementById('poleType').value,
    hasGuying: document.getElementById('poleGuying').checked,
    hasAlleyArm: document.getElementById('poleAlleyArm').checked,
    hasTransformer: document.getElementById('poleTransformer').checked
  };
  const send = async (p) => {
    try {
      await callApi('savePole', p);
      showToast('Pole saved to Google Sheets & Drive');
      document.getElementById('poleNumber').value = '';
      document.getElementById('poleImageFile').value = '';
      await refreshWorkspace();
    } catch (e) { showToast(e.message, true); }
  };
  const fileInput = document.getElementById('poleImageFile');
  if (fileInput.files && fileInput.files[0]) {
    const file = fileInput.files[0];
    const reader = new FileReader();
    reader.onload = () => {
      payload.imageBase64 = String(reader.result).split(',')[1];
      payload.imageMimeType = file.type || 'image/jpeg';
      send(payload);
    };
    reader.readAsDataURL(file);
  } else {
    send(payload);
  }
}

async function submitBulkPoles() {
  try {
    const res = await callApi('bulkImportPoles', {
      batchId: document.getElementById('bulkBatchSelect').value,
      csvText: document.getElementById('bulkCsvText').value
    });
    showToast('Imported ' + res.importedCount + ' poles');
    document.getElementById('bulkCsvText').value = '';
    await refreshWorkspace();
  } catch (e) { showToast(e.message, true); }
}

async function resolveIssuePrompt(issueId, poleNumber) {
  const notes = prompt('Enter PWG Engineering resolution notes for Pole ' + poleNumber + ':');
  if (notes === null) return;
  try {
    await callApi('updateIssueStatus', { issueId, newStatus: 'RESOLVED', resolutionNotes: notes });
    showToast('Issue resolved');
    await refreshWorkspace();
  } catch (e) { showToast(e.message, true); }
}

async function submitCreateAccount() {
  try {
    const modules = ALL_MODULES.filter(m => document.getElementById('mod_' + m.id).checked).map(m => m.id);
    await callApi('createAccount', {
      fullName: document.getElementById('accFullName').value,
      username: document.getElementById('accUsername').value,
      email: document.getElementById('accEmail').value,
      password: document.getElementById('accPassword').value,
      role: document.getElementById('accRole').value,
      modules
    });
    showToast('Account created');
    document.getElementById('accFullName').value = '';
    document.getElementById('accUsername').value = '';
    document.getElementById('accPassword').value = '';
    await refreshWorkspace();
  } catch (e) { showToast(e.message, true); }
}

async function toggleAccountActive(u) {
  try {
    await callApi('updateAccountAccess', {
      userId: u.id,
      role: u.role,
      active: !u.active,
      modules: u.modules,
      newPassword: ''
    });
    showToast('Account updated');
    await refreshWorkspace();
  } catch (e) { showToast(e.message, true); }
}

init();
