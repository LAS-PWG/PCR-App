/**
 * Pole Correctness Report System (PCRS) — PWG & Admin Web Portal Backend
 * Host 100% FREE on Google Apps Script (Extensions -> Apps Script inside your Google Sheet).
 *
 * Connected Database: Google Sheet 1CiNDBaoG3Tdm1NsfGZ-u5Ql0X7_N8iZuK8THjtcg2dY
 * Connected Storage:  Google Drive 1UmQ3YZKjNz3AzH501sryAqtP7VsUVsA4
 */

const CONFIG = {
  SPREADSHEET_ID: '1CiNDBaoG3Tdm1NsfGZ-u5Ql0X7_N8iZuK8THjtcg2dY',
  DRIVE_FOLDER_ID: '1UmQ3YZKjNz3AzH501sryAqtP7VsUVsA4',
  TABS: {
    USERS: 'Users',
    PROJECTS: 'Projects',
    BATCHES: 'Batches',
    POLES: 'Poles',
    FIELD_UPDATES: 'FieldUpdates',
    ISSUES: 'Issues',
    FINAL_INSPECTIONS: 'FinalInspections',
    POLE_AUDITS: 'PoleAudits'
  },
  SESSION_TTL_MS: 8 * 60 * 60 * 1000, // 8 hours (Web Portal)
  ANDROID_SESSION_TTL_MS: 30 * 24 * 60 * 60 * 1000 // 30 days (Android App)
};

const VALID_ROLES = ['ADMIN', 'PWG_ENGINEER', 'SPE', 'PE', 'PCO_INSPECTOR', 'VIEWER'];

const HEADERS = {
  Users: ['id', 'username', 'email', 'fullName', 'role', 'passwordSalt', 'passwordHash', 'active', 'modulesCsv', 'assignedSiteIdsCsv', 'createdAt'],
  Projects: ['id', 'siteCode', 'siteName', 'location', 'createdBy', 'createdAt'],
  Batches: ['id', 'projectId', 'siteCode', 'batchNumber', 'pcaNumbersCsv', 'assignedPcoId', 'assignedPcoName', 'meralcoStartDate', 'status', 'createdBy', 'createdAt', 'assignedPeId', 'assignedPeName', 'assignedPco2Id', 'assignedPco2Name'],
  Poles: ['id', 'projectId', 'batchId', 'pcaNumber', 'poleNumber', 'locationLotA', 'locationLotB', 'poleType', 'hasGuying', 'hasAlleyArm', 'hasTransformer', 'refImageDriveId', 'refImageUrl', 'refImageLocalPath', 'assignedPcoId', 'overallStatus', 'createdBy', 'createdAt'],
  FieldUpdates: ['id', 'poleId', 'poleNumber', 'batchId', 'category', 'status', 'notes', 'photoDriveId', 'photoUrl', 'photoLocalPath', 'updatedBy', 'updatedByRole', 'timestamp'],
  Issues: ['id', 'poleId', 'poleNumber', 'batchId', 'siteCode', 'category', 'severity', 'title', 'description', 'status', 'photoDriveId', 'photoUrl', 'photoLocalPath', 'reportedBy', 'reportedAt', 'resolutionNotes', 'resolvedBy', 'resolvedAt'],
  FinalInspections: ['id', 'poleId', 'poleNumber', 'batchId', 'siteCode', 'pcaNumber', 'locationLotA', 'locationLotB', 'unitConstructedA', 'unitConstructedB', 'platePoleNumber', 'isCenterBetweenLots', 'isOutsidePropertyLine', 'isVertical', 'isAnchorRodCentered', 'isAlleyArmParallel', 'poleErectionDate', 'dateInspected', 'remarks', 'photoDriveId', 'photoUrl', 'photoLocalPath', 'inspectedBy', 'updatedAt'],
  PoleAudits: ['id', 'poleId', 'poleNumber', 'batchId', 'siteCode', 'pcaNumber', 'locationLotA', 'locationLotB', 'unitConstructedA', 'unitConstructedB', 'platePoleNumber', 'isCenterBetweenLots', 'isOutsidePropertyLine', 'isVertical', 'isAnchorRodCentered', 'isAlleyArmParallel', 'poleErectionDate', 'dateInspected', 'remarks', 'photoDriveId', 'photoUrl', 'photoLocalPath', 'inspectedBy', 'updatedAt']
};

function doGet() {
  return HtmlService.createHtmlOutputFromFile('Index')
    .setTitle('Pole Correctness Report System — PWG & Admin Portal')
    .setXFrameOptionsMode(HtmlService.XFrameOptionsMode.DEFAULT)
    .addMetaTag('viewport', 'width=device-width, initial-scale=1');
}

/**
 * JSON API endpoint for the GitHub Pages hosted PWG & Admin Web Portal.
 * Accepts text/plain JSON body: { action: string, token?: string, payload?: object }
 */
function doPost(e) {
  try {
    const raw = (e && e.postData && e.postData.contents) ? e.postData.contents : '{}';
    const req = JSON.parse(raw);
    const action = String(req.action || '');
    const token = String(req.token || '');
    const p = req.payload || {};
    let result;

    switch (action) {
      case 'getBootstrapStatus':
        result = apiGetBootstrapStatus();
        break;
      case 'createInitialAdmin':
        result = apiCreateInitialAdmin(p.fullName, p.username, p.email, p.password);
        break;
      case 'login':
        result = apiLogin(p.identifier, p.password, p.client);
        break;
      case 'getWorkspace':
        result = apiGetWorkspace(token);
        break;
      case 'uploadPhoto':
        result = apiUploadPhoto(token, p);
        break;
      case 'syncWorkspace':
        result = apiSyncWorkspace(token, p);
        break;
      case 'addProjectSite':
        result = apiAddProjectSite(token, p.siteCode, p.siteName, p.location);
        break;
      case 'addBatch':
        result = apiAddBatch(token, p.projectId, p.batchSuffix, p.assignedPeId, p.assignedPcoId, p.assignedPco2Id);
        break;
      case 'linkPcasToBatch':
        result = apiLinkPcasToBatch(token, p.batchId, p.pcasRaw);
        break;
      case 'updateBatchTeam':
        result = apiUpdateBatchTeam(token, p.batchId, p.assignedPeId, p.assignedPcoId, p.assignedPco2Id);
        break;
      case 'savePole':
        result = apiSavePole(token, p);
        break;
      case 'bulkImportPoles':
        result = apiBulkImportPoles(token, p.batchId, p.csvText);
        break;
      case 'updateIssueStatus':
        result = apiUpdateIssueStatus(token, p.issueId, p.newStatus, p.resolutionNotes);
        break;
      case 'savePoleAudit':
        result = apiSavePoleAudit(token, p);
        break;
      case 'createAccount':
        result = apiCreateAccount(token, p);
        break;
      case 'updateAccountAccess':
        result = apiUpdateAccountAccess(token, p.userId, p.role, p.active, p.modules, p.newPassword);
        break;
      default:
        throw new Error('Unknown API action: ' + action);
    }

    return ContentService.createTextOutput(JSON.stringify({ ok: true, data: result }))
      .setMimeType(ContentService.MimeType.JSON);
  } catch (err) {
    return ContentService.createTextOutput(JSON.stringify({ ok: false, error: err.message || 'Server error' }))
      .setMimeType(ContentService.MimeType.JSON);
  }
}

// ==================== DATABASE HELPERS ====================

function getSpreadsheet_() {
  const ss = SpreadsheetApp.openById(CONFIG.SPREADSHEET_ID);
  Object.keys(HEADERS).forEach(function (tabName) {
    let sheet = ss.getSheetByName(tabName);
    const expectedHeader = HEADERS[tabName];
    if (!sheet) {
      sheet = ss.insertSheet(tabName);
      sheet.getRange(1, 1, 1, expectedHeader.length).setValues([expectedHeader]);
      sheet.setFrozenRows(1);
    } else if (sheet.getLastRow() === 0 || sheet.getLastColumn() < expectedHeader.length) {
      sheet.getRange(1, 1, 1, expectedHeader.length).setValues([expectedHeader]);
      sheet.setFrozenRows(1);
    }
  });
  return ss;
}

function safeCell_(val) {
  const str = String(val == null ? '' : val).trim();
  if (str.length > 0 && ['=', '+', '-', '@'].indexOf(str.charAt(0)) >= 0) {
    return "'" + str;
  }
  return str;
}

function cleanRead_(val) {
  const str = String(val == null ? '' : val).trim();
  return str.charAt(0) === "'" ? str.substring(1) : str;
}

function nowFormatted_() {
  return Utilities.formatDate(new Date(), Session.getScriptTimeZone() || 'Asia/Manila', 'yyyy-MM-dd HH:mm:ss');
}

function readTable_(ss, tabName) {
  const sheet = ss.getSheetByName(tabName);
  if (!sheet || sheet.getLastRow() < 2) return [];
  const header = HEADERS[tabName];
  const rows = sheet.getRange(2, 1, sheet.getLastRow() - 1, header.length).getValues();
  return rows.map(function (row, idx) {
    const obj = { _rowIndex: idx + 2 };
    header.forEach(function (col, cIdx) {
      obj[col] = cleanRead_(row[cIdx]);
    });
    return obj;
  }).filter(function (r) { return r.id !== ''; });
}

function appendRowObj_(ss, tabName, obj) {
  const sheet = ss.getSheetByName(tabName);
  const header = HEADERS[tabName];
  const row = header.map(function (col) {
    if (col === 'passwordSalt' || col === 'passwordHash') return String(obj[col] || '');
    return safeCell_(obj[col]);
  });
  sheet.appendRow(row);
}

function updateRowObj_(ss, tabName, rowIndex, obj) {
  const sheet = ss.getSheetByName(tabName);
  const header = HEADERS[tabName];
  const row = header.map(function (col) {
    if (col === 'passwordSalt' || col === 'passwordHash') return String(obj[col] || '');
    return safeCell_(obj[col]);
  });
  sheet.getRange(rowIndex, 1, 1, header.length).setValues([row]);
}

// ==================== SECURITY: PBKDF2-HMAC-SHA256 & SESSION TOKENS ====================

function getSessionSecret_() {
  const props = PropertiesService.getScriptProperties();
  let secret = props.getProperty('PCRS_SESSION_SECRET');
  if (!secret) {
    const bytes = [];
    for (let i = 0; i < 32; i++) bytes.push(Math.floor(Math.random() * 256));
    secret = Utilities.base64Encode(bytes) + Utilities.getUuid();
    props.setProperty('PCRS_SESSION_SECRET', secret);
  }
  return secret;
}

function constantTimeEquals_(a, b) {
  if (typeof a !== 'string' || typeof b !== 'string' || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

// Pure-JS SHA-256 + PBKDF2-HMAC-SHA256 (byte-for-byte compatible with Android PasswordHasher)
const SHA256_K = [
  0x428a2f98,0x71374491,0xb5c0fbcf,0xe9b5dba5,0x3956c25b,0x59f111f1,0x923f82a4,0xab1c5ed5,
  0xd807aa98,0x12835b01,0x243185be,0x550c7dc3,0x72be5d74,0x80deb1fe,0x9bdc06a7,0xc19bf174,
  0xe49b69c1,0xefbe4786,0x0fc19dc6,0x240ca1cc,0x2de92c6f,0x4a7484aa,0x5cb0a9dc,0x76f988da,
  0x983e5152,0xa831c66d,0xb00327c8,0xbf597fc7,0xc6e00bf3,0xd5a79147,0x06ca6351,0x14292967,
  0x27b70a85,0x2e1b2138,0x4d2c6dfc,0x53380d13,0x650a7354,0x766a0abb,0x81c2c92e,0x92722c85,
  0xa2bfe8a1,0xa81a664b,0xc24b8b70,0xc76c51a3,0xd192e819,0xd6990624,0xf40e3585,0x106aa070,
  0x19a4c116,0x1e376c08,0x2748774c,0x34b0bcb5,0x391c0cb3,0x4ed8aa4a,0x5b9cca4f,0x682e6ff3,
  0x748f82ee,0x78a5636f,0x84c87814,0x8cc70208,0x90befffa,0xa4506ceb,0xbef9a3f7,0xc67178f2
];

function sha256Bytes_(msg) {
  const len = msg.length;
  const bitLenHi = Math.floor((len * 8) / 0x100000000);
  const bitLenLo = (len * 8) >>> 0;
  const totalLen = ((len + 9 + 63) >> 6) << 6;
  const buf = new Uint8Array(totalLen);
  buf.set(msg, 0);
  buf[len] = 0x80;
  const dv = new DataView(buf.buffer);
  dv.setUint32(totalLen - 8, bitLenHi, false);
  dv.setUint32(totalLen - 4, bitLenLo, false);

  let h0 = 0x6a09e667, h1 = 0xbb67ae85, h2 = 0x3c6ef372, h3 = 0xa54ff53a;
  let h4 = 0x510e527f, h5 = 0x9b05688c, h6 = 0x1f83d9ab, h7 = 0x5be0cd19;
  const w = new Int32Array(64);

  for (let offset = 0; offset < totalLen; offset += 64) {
    for (let i = 0; i < 16; i++) w[i] = dv.getInt32(offset + i * 4, false);
    for (let i = 16; i < 64; i++) {
      const s0 = ((w[i - 15] >>> 7) | (w[i - 15] << 25)) ^ ((w[i - 15] >>> 18) | (w[i - 15] << 14)) ^ (w[i - 15] >>> 3);
      const s1 = ((w[i - 2] >>> 17) | (w[i - 2] << 15)) ^ ((w[i - 2] >>> 19) | (w[i - 2] << 13)) ^ (w[i - 2] >>> 10);
      w[i] = (w[i - 16] + s0 + w[i - 7] + s1) | 0;
    }
    let a = h0, b = h1, c = h2, d = h3, e = h4, f = h5, g = h6, h = h7;
    for (let i = 0; i < 64; i++) {
      const S1 = ((e >>> 6) | (e << 26)) ^ ((e >>> 11) | (e << 21)) ^ ((e >>> 25) | (e << 7));
      const ch = (e & f) ^ (~e & g);
      const t1 = (h + S1 + ch + SHA256_K[i] + w[i]) | 0;
      const S0 = ((a >>> 2) | (a << 30)) ^ ((a >>> 13) | (a << 19)) ^ ((a >>> 22) | (a << 10));
      const maj = (a & b) ^ (a & c) ^ (b & c);
      const t2 = (S0 + maj) | 0;
      h = g; g = f; f = e; e = (d + t1) | 0;
      d = c; c = b; b = a; a = (t1 + t2) | 0;
    }
    h0 = (h0 + a) | 0; h1 = (h1 + b) | 0; h2 = (h2 + c) | 0; h3 = (h3 + d) | 0;
    h4 = (h4 + e) | 0; h5 = (h5 + f) | 0; h6 = (h6 + g) | 0; h7 = (h7 + h) | 0;
  }
  const out = new Uint8Array(32);
  const odv = new DataView(out.buffer);
  [h0, h1, h2, h3, h4, h5, h6, h7].forEach(function (v, idx) { odv.setInt32(idx * 4, v, false); });
  return out;
}

function hmacSha256Precomputed_(ipad, opad, data) {
  const inner = new Uint8Array(64 + data.length);
  inner.set(ipad, 0);
  inner.set(data, 64);
  const innerHash = sha256Bytes_(inner);
  const outer = new Uint8Array(96);
  outer.set(opad, 0);
  outer.set(innerHash, 64);
  return sha256Bytes_(outer);
}

function pbkdf2Sha256Base64_(passwordStr, saltUint8, iterations) {
  const pwSigned = Utilities.newBlob(passwordStr).getBytes();
  let key = new Uint8Array(pwSigned.length);
  for (let i = 0; i < pwSigned.length; i++) key[i] = pwSigned[i] & 0xff;
  if (key.length > 64) key = sha256Bytes_(key);

  const ipad = new Uint8Array(64);
  const opad = new Uint8Array(64);
  for (let i = 0; i < 64; i++) {
    const kb = i < key.length ? key[i] : 0;
    ipad[i] = kb ^ 0x36;
    opad[i] = kb ^ 0x5c;
  }

  const saltBlock = new Uint8Array(saltUint8.length + 4);
  saltBlock.set(saltUint8, 0);
  saltBlock[saltUint8.length + 3] = 1; // Block index 1 (32 bytes = 256 bits)

  let u = hmacSha256Precomputed_(ipad, opad, saltBlock);
  const dk = new Uint8Array(32);
  dk.set(u, 0);
  for (let i = 1; i < iterations; i++) {
    u = hmacSha256Precomputed_(ipad, opad, u);
    for (let j = 0; j < 32; j++) dk[j] ^= u[j];
  }
  const signed = [];
  for (let i = 0; i < 32; i++) signed.push(dk[i] > 127 ? dk[i] - 256 : dk[i]);
  return Utilities.base64Encode(signed);
}

function hashPassword_(password) {
  const saltUint8 = new Uint8Array(16);
  const saltSigned = [];
  for (let i = 0; i < 16; i++) {
    const b = Math.floor(Math.random() * 256);
    saltUint8[i] = b;
    saltSigned.push(b > 127 ? b - 256 : b);
  }
  return {
    salt: Utilities.base64Encode(saltSigned),
    hash: pbkdf2Sha256Base64_(password, saltUint8, 65536)
  };
}

function verifyPassword_(password, saltB64, expectedHashB64) {
  if (!saltB64 || !expectedHashB64) return false;
  try {
    const raw = Utilities.base64Decode(saltB64);
    const saltUint8 = new Uint8Array(raw.length);
    for (let i = 0; i < raw.length; i++) saltUint8[i] = raw[i] & 0xff;
    const actual = pbkdf2Sha256Base64_(password, saltUint8, 65536);
    return constantTimeEquals_(actual, expectedHashB64);
  } catch (e) {
    return false;
  }
}

function issueSessionToken_(user, ttlMs) {
  const ttl = (typeof ttlMs === 'number' && ttlMs > 0) ? ttlMs : CONFIG.SESSION_TTL_MS;
  const exp = Date.now() + ttl;
  const payload = Utilities.base64EncodeWebSafe(JSON.stringify({ uid: user.id, role: user.role, exp: exp }));
  const sigBytes = Utilities.computeHmacSha256Signature(payload, getSessionSecret_());
  const sig = Utilities.base64EncodeWebSafe(sigBytes);
  return payload + '.' + sig;
}

function requireSession_(token, requiredModule) {
  if (!token || token.indexOf('.') < 0) throw new Error('Unauthorized: Please sign in.');
  const parts = token.split('.');
  const expectedSig = Utilities.base64EncodeWebSafe(Utilities.computeHmacSha256Signature(parts[0], getSessionSecret_()));
  if (!constantTimeEquals_(parts[1], expectedSig)) throw new Error('Invalid session token.');
  const payload = JSON.parse(Utilities.newBlob(Utilities.base64DecodeWebSafe(parts[0])).getDataAsString());
  if (!payload.exp || Date.now() > payload.exp) throw new Error('Session expired. Please sign in again.');

  const ss = getSpreadsheet_();
  const users = readTable_(ss, CONFIG.TABS.USERS);
  const user = users.find(function (u) { return u.id === payload.uid; });
  if (!user || user.active !== 'true') throw new Error('Account inactive or not found.');

  // Web portal is restricted to Admin, PWG Engineer, or explicitly authorized users
  const modules = (user.modulesCsv || '').split(',').map(function (m) { return m.trim(); }).filter(Boolean);
  const hasMod = user.role === 'ADMIN' || modules.indexOf(requiredModule) >= 0;
  if (requiredModule && !hasMod) {
    throw new Error('Access denied: Missing module permission (' + requiredModule + ').');
  }
  return { ss: ss, user: user, modules: modules };
}

function sanitizeUserForClient_(u) {
  return {
    id: u.id,
    username: u.username,
    email: u.email,
    fullName: u.fullName,
    role: u.role,
    active: u.active === 'true',
    modules: (u.modulesCsv || '').split(',').map(function (m) { return m.trim(); }).filter(Boolean),
    createdAt: u.createdAt
  };
}

// ==================== PUBLIC AUTH ENDPOINTS ====================

function apiGetBootstrapStatus() {
  const ss = getSpreadsheet_();
  const users = readTable_(ss, CONFIG.TABS.USERS);
  return {
    needsSetup: users.length === 0,
    spreadsheetId: CONFIG.SPREADSHEET_ID,
    driveFolderId: CONFIG.DRIVE_FOLDER_ID
  };
}

function apiCreateInitialAdmin(fullName, username, email, password) {
  const ss = getSpreadsheet_();
  const existing = readTable_(ss, CONFIG.TABS.USERS);
  if (existing.length > 0) throw new Error('System already initialized. Please sign in.');
  if (!fullName || !username || username.trim().length < 3 || !password || password.length < 6) {
    throw new Error('Provide full name, username (3+ chars), and password (6+ chars).');
  }
  const hashed = hashPassword_(password);
  const allModules = 'DASHBOARD,PWG_PROJECTS,PCO_FIELD_UPDATES,CAMERA_DRIVE_UPLOAD,ISSUE_MONITORING,FINAL_INSPECTION,POLE_AUDIT,ACCOUNT_MANAGEMENT';
  const admin = {
    id: 'USR-ADMIN-' + Date.now(),
    username: username.trim().toLowerCase(),
    email: (email || '').trim().toLowerCase(),
    fullName: fullName.trim(),
    role: 'ADMIN',
    passwordSalt: hashed.salt,
    passwordHash: hashed.hash,
    active: 'true',
    modulesCsv: allModules,
    assignedSiteIdsCsv: '',
    createdAt: nowFormatted_()
  };
  appendRowObj_(ss, CONFIG.TABS.USERS, admin);
  return { token: issueSessionToken_(admin), user: sanitizeUserForClient_(admin) };
}

function apiLogin(identifier, password, clientType) {
  const cleanId = String(identifier || '').trim().toLowerCase();
  if (!cleanId || !password) throw new Error('Enter username/email and password.');
  const ss = getSpreadsheet_();
  const users = readTable_(ss, CONFIG.TABS.USERS);
  const user = users.find(function (u) {
    return u.username.toLowerCase() === cleanId || (u.email && u.email.toLowerCase() === cleanId);
  });
  if (!user) throw new Error('Account not found.');
  if (user.active !== 'true') throw new Error('Account is deactivated.');

  const isAndroidClient = String(clientType || '').trim().toLowerCase() === 'android';
  if (!isAndroidClient) {
    const modules = (user.modulesCsv || '').split(',').map(function (m) { return m.trim(); });
    const portalAllowed = ['ADMIN', 'PWG_ENGINEER', 'SPE', 'PE'].indexOf(user.role) >= 0 ||
      modules.indexOf('PWG_PROJECTS') >= 0 ||
      modules.indexOf('POLE_AUDIT') >= 0 ||
      modules.indexOf('ACCOUNT_MANAGEMENT') >= 0;
    if (!portalAllowed) {
      throw new Error('Web Portal is restricted to Admin, PWG Engineer, SPE, and PE accounts. PCO inspectors should use the Android app.');
    }
  }
  if (!verifyPassword_(password, user.passwordSalt, user.passwordHash)) {
    throw new Error('Incorrect password.');
  }
  const ttl = isAndroidClient ? CONFIG.ANDROID_SESSION_TTL_MS : CONFIG.SESSION_TTL_MS;
  return { token: issueSessionToken_(user, ttl), user: sanitizeUserForClient_(user) };
}

// ==================== WORKSPACE DATA ENDPOINT ====================

function apiGetWorkspace(token) {
  const ctx = requireSession_(token, 'DASHBOARD');
  const ss = ctx.ss;
  const users = readTable_(ss, CONFIG.TABS.USERS).map(sanitizeUserForClient_);
  const projects = readTable_(ss, CONFIG.TABS.PROJECTS);
  const batches = readTable_(ss, CONFIG.TABS.BATCHES).map(function (b) {
    b.pcaNumbers = (b.pcaNumbersCsv || '').split(',').map(function (x) { return x.trim(); }).filter(Boolean);
    return b;
  });
  const poles = readTable_(ss, CONFIG.TABS.POLES);
  const fieldUpdates = readTable_(ss, CONFIG.TABS.FIELD_UPDATES);
  const issues = readTable_(ss, CONFIG.TABS.ISSUES);
  const finalInspections = readTable_(ss, CONFIG.TABS.FINAL_INSPECTIONS);
  const poleAudits = readTable_(ss, CONFIG.TABS.POLE_AUDITS);

  return {
    currentUser: sanitizeUserForClient_(ctx.user),
    spreadsheetId: CONFIG.SPREADSHEET_ID,
    driveFolderId: CONFIG.DRIVE_FOLDER_ID,
    users: users,
    projects: projects,
    batches: batches,
    poles: poles,
    fieldUpdates: fieldUpdates,
    issues: issues,
    finalInspections: finalInspections,
    poleAudits: poleAudits
  };
}

// ==================== PWG ENGINEER MUTATIONS ====================

function apiAddProjectSite(token, siteCode, siteName, location) {
  const ctx = requireSession_(token, 'PWG_PROJECTS');
  const code = String(siteCode || '').trim().toUpperCase();
  const name = String(siteName || '').trim();
  if (!code || !name) throw new Error('Site Code and Site Name are required.');
  const obj = {
    id: 'SITE-' + Date.now(),
    siteCode: code,
    siteName: name,
    location: String(location || '').trim(),
    createdBy: ctx.user.fullName,
    createdAt: nowFormatted_()
  };
  appendRowObj_(ctx.ss, CONFIG.TABS.PROJECTS, obj);
  return obj;
}

function resolveBatchTeam_(users, assignedPeId, assignedPcoId, assignedPco2Id) {
  const activeUsers = users.filter(function (u) { return u.active === 'true'; });
  const pe = activeUsers.find(function (u) { return u.id === assignedPeId; }) || null;
  const pco1 = activeUsers.find(function (u) { return u.id === assignedPcoId; }) || null;
  const pco2 = assignedPco2Id ? (activeUsers.find(function (u) { return u.id === assignedPco2Id; }) || null) : null;

  const hasEligiblePe = activeUsers.some(function (u) { return ['ADMIN', 'PWG_ENGINEER', 'SPE', 'PE'].indexOf(u.role) >= 0; });
  const hasEligiblePco = activeUsers.some(function (u) {
    return u.role === 'PCO_INSPECTOR' || (u.modulesCsv || '').indexOf('PCO_FIELD_UPDATES') >= 0;
  });
  if (hasEligiblePe && !pe) throw new Error('Assign 1 required PE (Project / Site Engineer).');
  if (hasEligiblePco && !pco1) throw new Error('Assign 1 required PCO (PCO 1).');
  if (pco1 && pco2 && pco1.id === pco2.id) throw new Error('Optional PCO 2 must be different from required PCO 1.');
  return { pe: pe, pco1: pco1, pco2: pco2 };
}

function apiAddBatch(token, projectId, batchSuffix, assignedPeId, assignedPcoId, assignedPco2Id) {
  const ctx = requireSession_(token, 'PWG_PROJECTS');
  const projects = readTable_(ctx.ss, CONFIG.TABS.PROJECTS);
  const project = projects.find(function (p) { return p.id === projectId; });
  if (!project) throw new Error('Project Site not found.');

  const suffix = String(batchSuffix || '').trim().toUpperCase();
  if (!suffix) throw new Error('Batch number suffix is required.');
  const batchNumber = suffix.indexOf(project.siteCode + '-') === 0 ? suffix : project.siteCode + '-' + suffix;

  const users = readTable_(ctx.ss, CONFIG.TABS.USERS);
  const team = resolveBatchTeam_(users, assignedPeId, assignedPcoId, assignedPco2Id);

  const obj = {
    id: 'BATCH-' + Date.now(),
    projectId: project.id,
    siteCode: project.siteCode,
    batchNumber: batchNumber,
    pcaNumbersCsv: '',
    assignedPcoId: team.pco1 ? team.pco1.id : '',
    assignedPcoName: team.pco1 ? team.pco1.fullName : '',
    meralcoStartDate: '',
    status: 'ACTIVE',
    createdBy: ctx.user.fullName,
    createdAt: nowFormatted_(),
    assignedPeId: team.pe ? team.pe.id : '',
    assignedPeName: team.pe ? team.pe.fullName : '',
    assignedPco2Id: team.pco2 ? team.pco2.id : '',
    assignedPco2Name: team.pco2 ? team.pco2.fullName : ''
  };
  appendRowObj_(ctx.ss, CONFIG.TABS.BATCHES, obj);
  return obj;
}

function apiLinkPcasToBatch(token, batchId, pcasRaw) {
  const ctx = requireSession_(token, 'PWG_PROJECTS');
  const batches = readTable_(ctx.ss, CONFIG.TABS.BATCHES);
  const batch = batches.find(function (b) { return b.id === batchId; });
  if (!batch) throw new Error('Select an existing Batch first.');

  const newPcas = String(pcasRaw || '').split(/[,;\n]/).map(function (s) { return s.trim().toUpperCase(); }).filter(Boolean);
  if (newPcas.length === 0) throw new Error('Enter at least one PCA Number to link.');

  const existingPcas = (batch.pcaNumbersCsv || '').split(',').map(function (s) { return s.trim().toUpperCase(); }).filter(Boolean);
  const merged = [];
  existingPcas.concat(newPcas).forEach(function (pca) {
    if (merged.indexOf(pca) < 0) merged.push(pca);
  });
  batch.pcaNumbersCsv = merged.join(',');
  updateRowObj_(ctx.ss, CONFIG.TABS.BATCHES, batch._rowIndex, batch);
  return { batchNumber: batch.batchNumber, pcaNumbers: merged, addedCount: merged.length - existingPcas.length };
}

function apiUpdateBatchTeam(token, batchId, assignedPeId, assignedPcoId, assignedPco2Id) {
  const ctx = requireSession_(token, 'PWG_PROJECTS');
  const batches = readTable_(ctx.ss, CONFIG.TABS.BATCHES);
  const batch = batches.find(function (b) { return b.id === batchId; });
  if (!batch) throw new Error('Batch not found.');

  const users = readTable_(ctx.ss, CONFIG.TABS.USERS);
  const team = resolveBatchTeam_(users, assignedPeId, assignedPcoId, assignedPco2Id);
  batch.assignedPeId = team.pe ? team.pe.id : '';
  batch.assignedPeName = team.pe ? team.pe.fullName : '';
  batch.assignedPcoId = team.pco1 ? team.pco1.id : '';
  batch.assignedPcoName = team.pco1 ? team.pco1.fullName : '';
  batch.assignedPco2Id = team.pco2 ? team.pco2.id : '';
  batch.assignedPco2Name = team.pco2 ? team.pco2.fullName : '';
  updateRowObj_(ctx.ss, CONFIG.TABS.BATCHES, batch._rowIndex, batch);
  return batch;
}

function apiSavePole(token, payload) {
  const ctx = requireSession_(token, 'PWG_PROJECTS');
  const pca = String(payload.pcaNumber || '').trim().toUpperCase();
  const poleNo = String(payload.poleNumber || '').trim().toUpperCase();
  const lotA = String(payload.locationLotA || '').trim();
  if (!pca || !poleNo || !lotA) throw new Error('PCA Number, Pole Number, and Block/Lot A are required.');

  let driveId = '';
  let driveUrl = '';
  if (payload.imageBase64 && payload.imageMimeType) {
    const allowedMimes = ['image/jpeg', 'image/png', 'image/webp'];
    const mime = allowedMimes.indexOf(payload.imageMimeType) >= 0 ? payload.imageMimeType : 'image/jpeg';
    const ext = mime === 'image/png' ? '.png' : mime === 'image/webp' ? '.webp' : '.jpg';
    const bytes = Utilities.base64Decode(payload.imageBase64);
    if (bytes.length > 10 * 1024 * 1024) {
      throw new Error('Reference image exceeds the 10 MB upload limit.');
    }
    const folder = DriveApp.getFolderById(CONFIG.DRIVE_FOLDER_ID);
    const safeName = 'PWG_REF_' + poleNo.replace(/[^A-Za-z0-9_-]/g, '_') + '_' + Date.now() + ext;
    const blob = Utilities.newBlob(bytes, mime, safeName);
    const file = folder.createFile(blob);
    driveId = file.getId();
    driveUrl = file.getUrl();
  }

  const batches = readTable_(ctx.ss, CONFIG.TABS.BATCHES);
  const batch = batches.find(function (b) { return b.id === payload.batchId; });
  if (!batch) throw new Error('Batch not found.');

  // Auto-link PCA onto batch if not already listed
  const batchPcas = (batch.pcaNumbersCsv || '').split(',').map(function (s) { return s.trim().toUpperCase(); }).filter(Boolean);
  if (batchPcas.indexOf(pca) < 0) {
    batchPcas.push(pca);
    batch.pcaNumbersCsv = batchPcas.join(',');
    updateRowObj_(ctx.ss, CONFIG.TABS.BATCHES, batch._rowIndex, batch);
  }

  const poles = readTable_(ctx.ss, CONFIG.TABS.POLES);
  const existing = payload.id ? poles.find(function (p) { return p.id === payload.id; }) : null;

  const obj = {
    id: existing ? existing.id : 'POLE-' + Date.now(),
    projectId: batch.projectId,
    batchId: batch.id,
    pcaNumber: pca,
    poleNumber: poleNo,
    locationLotA: lotA,
    locationLotB: String(payload.locationLotB || '').trim(),
    poleType: ['PRIMARY', 'SECONDARY', 'STUB'].indexOf(payload.poleType) >= 0 ? payload.poleType : 'PRIMARY',
    hasGuying: String(Boolean(payload.hasGuying)),
    hasAlleyArm: String(Boolean(payload.hasAlleyArm)),
    hasTransformer: String(Boolean(payload.hasTransformer)),
    refImageDriveId: driveId || (existing ? existing.refImageDriveId : ''),
    refImageUrl: driveUrl || (existing ? existing.refImageUrl : ''),
    refImageLocalPath: existing ? existing.refImageLocalPath : '',
    assignedPcoId: batch.assignedPcoId || '',
    overallStatus: existing ? existing.overallStatus : 'PENDING',
    createdBy: existing ? existing.createdBy : ctx.user.fullName,
    createdAt: existing ? existing.createdAt : nowFormatted_()
  };

  if (existing) {
    updateRowObj_(ctx.ss, CONFIG.TABS.POLES, existing._rowIndex, obj);
  } else {
    appendRowObj_(ctx.ss, CONFIG.TABS.POLES, obj);
  }
  return obj;
}

function apiBulkImportPoles(token, batchId, csvText) {
  const ctx = requireSession_(token, 'PWG_PROJECTS');
  const batches = readTable_(ctx.ss, CONFIG.TABS.BATCHES);
  const batch = batches.find(function (b) { return b.id === batchId; });
  if (!batch) throw new Error('Select a valid Batch.');

  const lines = String(csvText || '').split(/\r?\n/).map(function (l) { return l.trim(); }).filter(Boolean);
  const existingPcas = (batch.pcaNumbersCsv || '').split(',').map(function (s) { return s.trim().toUpperCase(); }).filter(Boolean);
  const defaultPca = existingPcas[0] || '';
  const now = nowFormatted_();
  let added = 0;
  const discoveredPcas = existingPcas.slice();

  lines.forEach(function (line, idx) {
    const delim = line.indexOf('\t') >= 0 ? '\t' : ',';
    const cols = line.split(delim).map(function (c) { return c.trim().replace(/^"|"$/g, ''); });
    if (idx === 0 && ((cols[0] && cols[0].toLowerCase().indexOf('pca') >= 0) || (cols[1] && cols[1].toLowerCase().indexOf('pole') >= 0))) return;
    if (cols.length < 2) return;
    const pca = (cols[0] || defaultPca).toUpperCase();
    const poleNo = (cols[1] || '').toUpperCase();
    if (!poleNo) return;
    if (pca && discoveredPcas.indexOf(pca) < 0) discoveredPcas.push(pca);
    const typeRaw = (cols[4] || 'PRIMARY').toUpperCase();
    const poleType = typeRaw.indexOf('SEC') === 0 ? 'SECONDARY' : typeRaw.indexOf('STUB') === 0 ? 'STUB' : 'PRIMARY';
    const yesFn = function (v) { return /^(y|yes|true|with)$/i.test(String(v || '').trim()); };

    appendRowObj_(ctx.ss, CONFIG.TABS.POLES, {
      id: 'POLE-' + Date.now() + '-' + idx,
      projectId: batch.projectId,
      batchId: batch.id,
      pcaNumber: pca,
      poleNumber: poleNo,
      locationLotA: cols[2] || 'TBD',
      locationLotB: cols[3] || '',
      poleType: poleType,
      hasGuying: String(yesFn(cols[5])),
      hasAlleyArm: String(yesFn(cols[6])),
      hasTransformer: String(yesFn(cols[7])),
      refImageDriveId: '',
      refImageUrl: '',
      refImageLocalPath: '',
      assignedPcoId: batch.assignedPcoId || '',
      overallStatus: 'PENDING',
      createdBy: ctx.user.fullName,
      createdAt: now
    });
    added++;
  });

  if (discoveredPcas.length > existingPcas.length) {
    batch.pcaNumbersCsv = discoveredPcas.join(',');
    updateRowObj_(ctx.ss, CONFIG.TABS.BATCHES, batch._rowIndex, batch);
  }
  return { importedCount: added };
}

// ==================== PWG POLE AUDIT (SAME REV: 2022Jan25 FORMAT) ====================

function apiSavePoleAudit(token, payload) {
  const ctx = requireSession_(token, 'POLE_AUDIT');
  const poles = readTable_(ctx.ss, CONFIG.TABS.POLES);
  const pole = poles.find(function (p) { return p.id === payload.poleId; });
  if (!pole) throw new Error('Select a valid pole to audit.');

  const batches = readTable_(ctx.ss, CONFIG.TABS.BATCHES);
  const batch = batches.find(function (b) { return b.id === pole.batchId; });
  const audits = readTable_(ctx.ss, CONFIG.TABS.POLE_AUDITS);
  const existing = audits.find(function (a) { return a.poleId === pole.id; }) || null;

  let driveId = existing ? existing.photoDriveId : '';
  let driveUrl = existing ? existing.photoUrl : '';
  if (payload.imageBase64 && payload.imageMimeType) {
    const allowedMimes = ['image/jpeg', 'image/png', 'image/webp'];
    const mime = allowedMimes.indexOf(payload.imageMimeType) >= 0 ? payload.imageMimeType : 'image/jpeg';
    const folder = DriveApp.getFolderById(CONFIG.DRIVE_FOLDER_ID);
    const bytes = Utilities.base64Decode(payload.imageBase64);
    const safeName = 'PWG_AUDIT_' + pole.poleNumber.replace(/[^A-Za-z0-9_-]/g, '_') + '_' + Date.now() + '.jpg';
    const blob = Utilities.newBlob(bytes, mime, safeName);
    const file = folder.createFile(blob);
    driveId = file.getId();
    driveUrl = file.getUrl();
  }

  const normCheck = function (v, allowNa) {
    const s = String(v || '').trim().toUpperCase();
    if (s === 'Y' || s === 'YES') return 'Y';
    if (s === 'N' || s === 'NO') return 'N';
    if (allowNa && (s === 'N/A' || s === 'NA')) return 'N/A';
    return '';
  };

  const todayStr = Utilities.formatDate(new Date(), Session.getScriptTimeZone() || 'Asia/Manila', 'yyyy-MM-dd');
  const obj = {
    id: existing ? existing.id : 'AUD-' + Date.now(),
    poleId: pole.id,
    poleNumber: pole.poleNumber,
    batchId: pole.batchId,
    siteCode: batch ? batch.siteCode : '',
    pcaNumber: pole.pcaNumber,
    locationLotA: pole.locationLotA,
    locationLotB: pole.locationLotB,
    unitConstructedA: String(payload.unitConstructedA || '').trim(),
    unitConstructedB: String(payload.unitConstructedB || '').trim(),
    platePoleNumber: String(payload.platePoleNumber || '').trim() || pole.poleNumber,
    isCenterBetweenLots: normCheck(payload.isCenterBetweenLots, false),
    isOutsidePropertyLine: normCheck(payload.isOutsidePropertyLine, false),
    isVertical: normCheck(payload.isVertical, false),
    isAnchorRodCentered: normCheck(payload.isAnchorRodCentered, true),
    isAlleyArmParallel: normCheck(payload.isAlleyArmParallel, true),
    poleErectionDate: String(payload.poleErectionDate || '').trim(),
    dateInspected: String(payload.dateInspected || '').trim() || todayStr,
    remarks: String(payload.remarks || '').trim(),
    photoDriveId: driveId,
    photoUrl: driveUrl,
    photoLocalPath: existing ? existing.photoLocalPath : '',
    inspectedBy: ctx.user.fullName,
    updatedAt: nowFormatted_()
  };

  if (existing) {
    updateRowObj_(ctx.ss, CONFIG.TABS.POLE_AUDITS, existing._rowIndex, obj);
  } else {
    appendRowObj_(ctx.ss, CONFIG.TABS.POLE_AUDITS, obj);
  }
  return obj;
}

// ==================== ISSUE MONITORING RESOLUTION ====================

function apiUpdateIssueStatus(token, issueId, newStatus, resolutionNotes) {
  const ctx = requireSession_(token, 'ISSUE_MONITORING');
  const issues = readTable_(ctx.ss, CONFIG.TABS.ISSUES);
  const issue = issues.find(function (i) { return i.id === issueId; });
  if (!issue) throw new Error('Issue not found.');
  if (['OPEN', 'IN_REVIEW', 'RESOLVED'].indexOf(newStatus) < 0) throw new Error('Invalid status.');

  issue.status = newStatus;
  issue.resolutionNotes = String(resolutionNotes || '').trim();
  if (newStatus === 'RESOLVED') {
    issue.resolvedBy = ctx.user.fullName;
    issue.resolvedAt = nowFormatted_();
  }
  updateRowObj_(ctx.ss, CONFIG.TABS.ISSUES, issue._rowIndex, issue);
  return issue;
}

// ==================== ADMIN ACCOUNT & MODULAR ACCESS MANAGEMENT ====================

function apiCreateAccount(token, payload) {
  const ctx = requireSession_(token, 'ACCOUNT_MANAGEMENT');
  const fullName = String(payload.fullName || '').trim();
  const username = String(payload.username || '').trim().toLowerCase();
  const email = String(payload.email || '').trim().toLowerCase();
  const password = String(payload.password || '');
  const role = String(payload.role || 'PCO_INSPECTOR');

  if (VALID_ROLES.indexOf(role) < 0) throw new Error('Invalid role: ' + role);
  if (!fullName || username.length < 3 || password.length < 6) {
    throw new Error('Enter full name, username (3+ chars), and password (6+ chars).');
  }
  const users = readTable_(ctx.ss, CONFIG.TABS.USERS);
  if (users.some(function (u) { return u.username.toLowerCase() === username; })) {
    throw new Error('Username already exists.');
  }
  const hashed = hashPassword_(password);
  const modules = Array.isArray(payload.modules) ? payload.modules.join(',') : 'DASHBOARD';
  const obj = {
    id: 'USR-' + Date.now(),
    username: username,
    email: email,
    fullName: fullName,
    role: role,
    passwordSalt: hashed.salt,
    passwordHash: hashed.hash,
    active: 'true',
    modulesCsv: modules,
    assignedSiteIdsCsv: '',
    createdAt: nowFormatted_()
  };
  appendRowObj_(ctx.ss, CONFIG.TABS.USERS, obj);
  return sanitizeUserForClient_(obj);
}

function apiUpdateAccountAccess(token, userId, role, active, modulesList, newPassword) {
  const ctx = requireSession_(token, 'ACCOUNT_MANAGEMENT');
  if (VALID_ROLES.indexOf(role) < 0) throw new Error('Invalid role: ' + role);
  const users = readTable_(ctx.ss, CONFIG.TABS.USERS);
  const target = users.find(function (u) { return u.id === userId; });
  if (!target) throw new Error('User not found.');
  if (target.id === ctx.user.id && !active) throw new Error('Cannot deactivate your own active Admin account.');

  target.role = role;
  target.active = String(Boolean(active));
  target.modulesCsv = (modulesList || []).join(',');
  if (newPassword && String(newPassword).length >= 6) {
    const hashed = hashPassword_(String(newPassword));
    target.passwordSalt = hashed.salt;
    target.passwordHash = hashed.hash;
  }
  updateRowObj_(ctx.ss, CONFIG.TABS.USERS, target._rowIndex, target);
  return sanitizeUserForClient_(target);
}

// ==================== ANDROID LIVE PHOTO UPLOAD & WORKSPACE SYNC ====================

function apiUploadPhoto(token, payload) {
  const ctx = requireSession_(token, null);
  const allowedUploadModules = ['CAMERA_DRIVE_UPLOAD', 'PWG_PROJECTS', 'ISSUE_MONITORING', 'FINAL_INSPECTION', 'POLE_AUDIT'];
  const canUpload = ctx.user.role === 'ADMIN' || allowedUploadModules.some(function (m) {
    return ctx.modules.indexOf(m) >= 0;
  });
  if (!canUpload) {
    throw new Error('Access denied: Photo upload permission is disabled for your account.');
  }
  const base64Data = String(payload.imageBase64 || '').trim();
  if (!base64Data) throw new Error('Image data is required.');
  const allowedMimes = ['image/jpeg', 'image/png', 'image/webp'];
  const mime = allowedMimes.indexOf(payload.mimeType) >= 0 ? payload.mimeType : 'image/jpeg';
  const bytes = Utilities.base64Decode(base64Data);
  if (bytes.length > 10 * 1024 * 1024) {
    throw new Error('Photo exceeds the 10 MB upload limit.');
  }
  const rawName = String(payload.fileName || ('PCRS_' + Date.now() + '.jpg'));
  const safeName = rawName.replace(/[^A-Za-z0-9._-]/g, '_').substring(0, 120);
  const folder = DriveApp.getFolderById(CONFIG.DRIVE_FOLDER_ID);
  const blob = Utilities.newBlob(bytes, mime, safeName || ('PCRS_' + Date.now() + '.jpg'));
  const file = folder.createFile(blob);
  return {
    driveFileId: file.getId(),
    webViewLink: file.getUrl()
  };
}

function upsertTableById_(ss, tabName, incomingItems, transformItem) {
  if (!Array.isArray(incomingItems) || incomingItems.length === 0) return;
  const existing = readTable_(ss, tabName);
  const byId = {};
  existing.forEach(function (row) { byId[row.id] = row; });

  incomingItems.forEach(function (raw) {
    if (!raw || !raw.id) return;
    const id = String(raw.id).trim();
    if (!id) return;
    const prev = byId[id] || null;
    const nextObj = transformItem(raw, prev);
    if (!nextObj) return;
    if (prev) {
      updateRowObj_(ss, tabName, prev._rowIndex, nextObj);
      byId[id] = Object.assign({ _rowIndex: prev._rowIndex }, nextObj);
    } else {
      appendRowObj_(ss, tabName, nextObj);
      byId[id] = nextObj;
    }
  });
}

function apiSyncWorkspace(token, payload) {
  const ctx = requireSession_(token, 'DASHBOARD');
  const lock = LockService.getScriptLock();
  lock.waitLock(25000);
  try {
    const ss = ctx.ss;
    const isAdmin = ctx.user.role === 'ADMIN';
    const hasMod = function (m) { return isAdmin || ctx.modules.indexOf(m) >= 0; };

    if (hasMod('PWG_PROJECTS')) {
      upsertTableById_(ss, CONFIG.TABS.PROJECTS, payload.projects, function (raw, prev) {
        return {
          id: String(raw.id).trim(),
          siteCode: String(raw.siteCode || '').trim().toUpperCase(),
          siteName: String(raw.siteName || '').trim(),
          location: String(raw.location || '').trim(),
          createdBy: String(raw.createdBy || (prev ? prev.createdBy : ctx.user.fullName)).trim(),
          createdAt: String(raw.createdAt || (prev ? prev.createdAt : nowFormatted_())).trim()
        };
      });

      upsertTableById_(ss, CONFIG.TABS.BATCHES, payload.batches, function (raw, prev) {
        const pcasCsv = Array.isArray(raw.pcaNumbers)
          ? raw.pcaNumbers.map(function (x) { return String(x || '').trim().toUpperCase(); }).filter(Boolean).join(',')
          : String(raw.pcaNumbersCsv || '').trim();
        return {
          id: String(raw.id).trim(),
          projectId: String(raw.projectId || '').trim(),
          siteCode: String(raw.siteCode || '').trim().toUpperCase(),
          batchNumber: String(raw.batchNumber || '').trim().toUpperCase(),
          pcaNumbersCsv: pcasCsv,
          assignedPcoId: String(raw.assignedPcoId || '').trim(),
          assignedPcoName: String(raw.assignedPcoName || '').trim(),
          meralcoStartDate: String(raw.meralcoStartDate || (prev ? prev.meralcoStartDate : '')).trim(),
          status: String(raw.status || (prev ? prev.status : 'ACTIVE')).trim(),
          createdBy: String(raw.createdBy || (prev ? prev.createdBy : ctx.user.fullName)).trim(),
          createdAt: String(raw.createdAt || (prev ? prev.createdAt : nowFormatted_())).trim(),
          assignedPeId: String(raw.assignedPeId || '').trim(),
          assignedPeName: String(raw.assignedPeName || '').trim(),
          assignedPco2Id: String(raw.assignedPco2Id || '').trim(),
          assignedPco2Name: String(raw.assignedPco2Name || '').trim()
        };
      });

      upsertTableById_(ss, CONFIG.TABS.POLES, payload.poles, function (raw, prev) {
        const pt = String(raw.poleType || 'PRIMARY').trim().toUpperCase();
        return {
          id: String(raw.id).trim(),
          projectId: String(raw.projectId || '').trim(),
          batchId: String(raw.batchId || '').trim(),
          pcaNumber: String(raw.pcaNumber || '').trim().toUpperCase(),
          poleNumber: String(raw.poleNumber || '').trim().toUpperCase(),
          locationLotA: String(raw.locationLotA || '').trim(),
          locationLotB: String(raw.locationLotB || '').trim(),
          poleType: ['PRIMARY', 'SECONDARY', 'STUB'].indexOf(pt) >= 0 ? pt : 'PRIMARY',
          hasGuying: String(Boolean(raw.hasGuying)),
          hasAlleyArm: String(Boolean(raw.hasAlleyArm)),
          hasTransformer: String(Boolean(raw.hasTransformer)),
          refImageDriveId: String(raw.refImageDriveId || (prev ? prev.refImageDriveId : '')).trim(),
          refImageUrl: String(raw.refImageUrl || (prev ? prev.refImageUrl : '')).trim(),
          refImageLocalPath: String(raw.refImageLocalPath || (prev ? prev.refImageLocalPath : '')).trim(),
          assignedPcoId: String(raw.assignedPcoId || '').trim(),
          overallStatus: String(raw.overallStatus || (prev ? prev.overallStatus : 'PENDING')).trim(),
          createdBy: String(raw.createdBy || (prev ? prev.createdBy : ctx.user.fullName)).trim(),
          createdAt: String(raw.createdAt || (prev ? prev.createdAt : nowFormatted_())).trim()
        };
      });
    } else if (hasMod('PCO_FIELD_UPDATES') || hasMod('FINAL_INSPECTION')) {
      // Allow PCOs / Inspectors to update batch Meralco start date / status and pole overallStatus on existing rows only
      upsertTableById_(ss, CONFIG.TABS.BATCHES, payload.batches, function (raw, prev) {
        if (!prev) return null;
        const nextDate = String(raw.meralcoStartDate || '').trim();
        const nextStatus = String(raw.status || '').trim();
        if (nextDate === prev.meralcoStartDate && nextStatus === prev.status) return null;
        return Object.assign({}, prev, {
          meralcoStartDate: nextDate || prev.meralcoStartDate,
          status: nextStatus || prev.status
        });
      });

      upsertTableById_(ss, CONFIG.TABS.POLES, payload.poles, function (raw, prev) {
        if (!prev) return null;
        const nextStatus = String(raw.overallStatus || '').trim();
        if (!nextStatus || nextStatus === prev.overallStatus) return null;
        return Object.assign({}, prev, { overallStatus: nextStatus });
      });
    }

    if (hasMod('PCO_FIELD_UPDATES')) {
      upsertTableById_(ss, CONFIG.TABS.FIELD_UPDATES, payload.fieldUpdates, function (raw, prev) {
        return {
          id: String(raw.id).trim(),
          poleId: String(raw.poleId || '').trim(),
          poleNumber: String(raw.poleNumber || '').trim().toUpperCase(),
          batchId: String(raw.batchId || '').trim(),
          category: String(raw.category || 'EXCAVATION').trim(),
          status: String(raw.status || 'ONGOING').trim(),
          notes: String(raw.notes || '').trim(),
          photoDriveId: String(raw.photoDriveId || (prev ? prev.photoDriveId : '')).trim(),
          photoUrl: String(raw.photoUrl || (prev ? prev.photoUrl : '')).trim(),
          photoLocalPath: String(raw.photoLocalPath || (prev ? prev.photoLocalPath : '')).trim(),
          updatedBy: String(raw.updatedBy || ctx.user.fullName).trim(),
          updatedByRole: String(raw.updatedByRole || ctx.user.role).trim(),
          timestamp: String(raw.timestamp || nowFormatted_()).trim()
        };
      });
    }

    if (hasMod('ISSUE_MONITORING')) {
      upsertTableById_(ss, CONFIG.TABS.ISSUES, payload.issues, function (raw, prev) {
        const st = String(raw.status || 'OPEN').trim().toUpperCase();
        return {
          id: String(raw.id).trim(),
          poleId: String(raw.poleId || '').trim(),
          poleNumber: String(raw.poleNumber || '').trim().toUpperCase(),
          batchId: String(raw.batchId || '').trim(),
          siteCode: String(raw.siteCode || '').trim().toUpperCase(),
          category: String(raw.category || 'EXCAVATION').trim(),
          severity: String(raw.severity || 'MEDIUM').trim().toUpperCase(),
          title: String(raw.title || '').trim(),
          description: String(raw.description || '').trim(),
          status: ['OPEN', 'IN_REVIEW', 'RESOLVED'].indexOf(st) >= 0 ? st : 'OPEN',
          photoDriveId: String(raw.photoDriveId || (prev ? prev.photoDriveId : '')).trim(),
          photoUrl: String(raw.photoUrl || (prev ? prev.photoUrl : '')).trim(),
          photoLocalPath: String(raw.photoLocalPath || (prev ? prev.photoLocalPath : '')).trim(),
          reportedBy: String(raw.reportedBy || (prev ? prev.reportedBy : ctx.user.fullName)).trim(),
          reportedAt: String(raw.reportedAt || (prev ? prev.reportedAt : nowFormatted_())).trim(),
          resolutionNotes: String(raw.resolutionNotes || '').trim(),
          resolvedBy: String(raw.resolvedBy || '').trim(),
          resolvedAt: String(raw.resolvedAt || '').trim()
        };
      });
    }

    const mapInspectionRow = function (raw, prev) {
      return {
        id: String(raw.id).trim(),
        poleId: String(raw.poleId || '').trim(),
        poleNumber: String(raw.poleNumber || '').trim().toUpperCase(),
        batchId: String(raw.batchId || '').trim(),
        siteCode: String(raw.siteCode || '').trim().toUpperCase(),
        pcaNumber: String(raw.pcaNumber || '').trim().toUpperCase(),
        locationLotA: String(raw.locationLotA || '').trim(),
        locationLotB: String(raw.locationLotB || '').trim(),
        unitConstructedA: String(raw.unitConstructedA || '').trim(),
        unitConstructedB: String(raw.unitConstructedB || '').trim(),
        platePoleNumber: String(raw.platePoleNumber || '').trim(),
        isCenterBetweenLots: String(raw.isCenterBetweenLots || '').trim(),
        isOutsidePropertyLine: String(raw.isOutsidePropertyLine || '').trim(),
        isVertical: String(raw.isVertical || '').trim(),
        isAnchorRodCentered: String(raw.isAnchorRodCentered || '').trim(),
        isAlleyArmParallel: String(raw.isAlleyArmParallel || '').trim(),
        poleErectionDate: String(raw.poleErectionDate || '').trim(),
        dateInspected: String(raw.dateInspected || '').trim(),
        remarks: String(raw.remarks || '').trim(),
        photoDriveId: String(raw.photoDriveId || (prev ? prev.photoDriveId : '')).trim(),
        photoUrl: String(raw.photoUrl || (prev ? prev.photoUrl : '')).trim(),
        photoLocalPath: String(raw.photoLocalPath || (prev ? prev.photoLocalPath : '')).trim(),
        inspectedBy: String(raw.inspectedBy || ctx.user.fullName).trim(),
        updatedAt: String(raw.updatedAt || nowFormatted_()).trim()
      };
    };

    if (hasMod('FINAL_INSPECTION')) {
      upsertTableById_(ss, CONFIG.TABS.FINAL_INSPECTIONS, payload.finalInspections, mapInspectionRow);
    }

    if (hasMod('POLE_AUDIT')) {
      upsertTableById_(ss, CONFIG.TABS.POLE_AUDITS, payload.poleAudits, mapInspectionRow);
    }

    if (hasMod('ACCOUNT_MANAGEMENT')) {
      upsertTableById_(ss, CONFIG.TABS.USERS, payload.users, function (raw, prev) {
        const role = String(raw.role || (prev ? prev.role : 'PCO_INSPECTOR')).trim();
        if (VALID_ROLES.indexOf(role) < 0) return null;
        const activeBool = raw.active !== false && String(raw.active) !== 'false';
        if (prev && prev.id === ctx.user.id && !activeBool) return null;
        const incomingSalt = String(raw.passwordSalt || '').trim();
        const incomingHash = String(raw.passwordHash || '').trim();
        const finalSalt = incomingSalt || (prev ? prev.passwordSalt : '');
        const finalHash = incomingHash || (prev ? prev.passwordHash : '');
        if (!finalSalt || !finalHash) return null;
        const modulesCsv = Array.isArray(raw.modules)
          ? raw.modules.join(',')
          : String(raw.modulesCsv || (prev ? prev.modulesCsv : 'DASHBOARD')).trim();
        return {
          id: String(raw.id).trim(),
          username: String(raw.username || (prev ? prev.username : '')).trim().toLowerCase(),
          email: String(raw.email || (prev ? prev.email : '')).trim().toLowerCase(),
          fullName: String(raw.fullName || (prev ? prev.fullName : '')).trim(),
          role: role,
          passwordSalt: finalSalt,
          passwordHash: finalHash,
          active: String(activeBool),
          modulesCsv: modulesCsv,
          assignedSiteIdsCsv: prev ? prev.assignedSiteIdsCsv : '',
          createdAt: String(raw.createdAt || (prev ? prev.createdAt : nowFormatted_())).trim()
        };
      });
    }

    return apiGetWorkspace(token);
  } finally {
    lock.releaseLock();
  }
}
