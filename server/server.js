/**
 * sfp餐馆 · 云端厨房服务
 * 零依赖，单文件。数据落在 JSON 文件里，重启不丢（同一沙箱内）。
 *
 * 设计原则：服务端是唯一真相。客户端只做乐观更新，2 秒轮询拉取增量事件。
 */
const http = require('http');
const fs = require('fs');
const path = require('path');
const os = require('os');
const crypto = require('crypto');

const PORT = Number(process.env.PORT || 3000);
const HOST = '0.0.0.0';

// ---------- 存储 ----------
function pickDataDir() {
  const candidates = [
    process.env.DATA_DIR,
    path.join(__dirname, 'data'),
    path.join(os.tmpdir(), 'chef-foodie-data')
  ].filter(Boolean);
  for (const dir of candidates) {
    try {
      fs.mkdirSync(dir, { recursive: true });
      fs.accessSync(dir, fs.constants.W_OK);
      return dir;
    } catch (e) { /* try next */ }
  }
  return os.tmpdir();
}

const DATA_DIR = pickDataDir();
const DATA_FILE = path.join(DATA_DIR, 'kitchens.json');
// 菜品照片（开发模式下的云端配图）
const PHOTO_DIR = path.join(DATA_DIR, 'photos');
try { fs.mkdirSync(PHOTO_DIR, { recursive: true }); } catch (e) { console.error('photodir', e.message); }
const PHOTO_MAX_BYTES = 1_200_000;

// 聊天归档：主文件只保留最近 CHAT_KEEP 条，溢出的追加到这目录，避免主 JSON 无限膨胀
const CHAT_ARCHIVE_DIR = path.join(DATA_DIR, 'chat-archive');
try { fs.mkdirSync(CHAT_ARCHIVE_DIR, { recursive: true }); } catch (e) { console.error('archivedir', e.message); }

// 数据快照：每次启动先给上一版 kitchens.json 拍一张，保留最近 BACKUP_KEEP 份。
// 平台重发布会保留沙箱目录，但新代码仍可能把老数据读错/写坏 —— 有一份快照才能退回去。
const BACKUP_DIR = path.join(DATA_DIR, 'backups');
try { fs.mkdirSync(BACKUP_DIR, { recursive: true }); } catch (e) { console.error('backupdir', e.message); }
const BACKUP_KEEP = 10;
const BACKUP_NAME_RE = /^kitchens-\d{8}-\d{6,9}\.json$/;
const CHAT_KEEP = 400;
const CHAT_TEXT_MAX = 600;          // 单条消息字数上限
const CHAT_ENC_MAX = 4000;          // 密文长度上限（600 字中文加密后约 2.4KB，留足余量）
const CHAT_KINDS = ['text', 'image', 'nudge', 'sticker'];
const CHAT_SALT_MAX = 64;           // 聊天密钥的派生盐（base64），不是秘密
const CHAT_WRAP_MAX = 400;          // 被口令密钥包起来的聊天密钥
const CHAT_PHOTO_MAX_BYTES = 400_000; // 聊天图比菜品图小：客户端压到 ~200KB
const PASS_MAX_LEN = 20;
// 管理类接口（管理台/清库）的令牌：环境变量优先，其次同目录 admin.key（本地生成、gitignore 不入库，随部署目录上传）
function loadAdminToken() {
  const env = String(process.env.ADMIN_TOKEN || '').trim();
  if (env) return env;
  try { return fs.readFileSync(path.join(__dirname, 'admin.key'), 'utf8').trim(); } catch (e) { return ''; }
}
const ADMIN_TOKEN = loadAdminToken();
function adminTokenOk(req, body) {
  if (!ADMIN_TOKEN) return false;
  const got = String(req.headers['x-admin-token'] || (body && body.token) || '');
  const a = Buffer.from(got);
  const b = Buffer.from(ADMIN_TOKEN);
  return a.length === b.length && crypto.timingSafeEqual(a, b);
}


let db = { kitchens: {} };
let dataState = 'missing';   // ok | missing | bad
let restoredFrom = null;     // 从哪份快照救回来的

// 先备份上一版，再读 —— 顺序反了就等于拿坏文件覆盖了好快照
snapshot('boot');
dataState = loadDb();
if (dataState === 'bad') {
  // 文件在、但读不出来（写一半断电、字段被写坏）：绝不能开个空库接着写
  const hit = restoreFromBackup();
  if (hit) {
    restoredFrom = hit.name;
    dataState = 'restored';
    console.error('data restored from backup', hit.name, 'kitchens=' + hit.kitchens);
  }
}

let saveTimer = null;
function save() {
  if (saveTimer) return;
  saveTimer = setTimeout(() => {
    saveTimer = null;
    try {
      checkDrop();
      fs.writeFileSync(DATA_FILE, JSON.stringify(db));
    } catch (e) {
      console.error('save failed', e.message);
    }
  }, 250);
}

/** 立刻落盘：迁移/清理这类一次性操作不能等 250ms 防抖 */
function flush() {
  if (saveTimer) { clearTimeout(saveTimer); saveTimer = null; }
  try {
    fs.writeFileSync(DATA_FILE, JSON.stringify(db));
  } catch (e) {
    console.error('flush failed', e.message);
  }
}

// ---------- 一次性迁移：分数机制改版后清空旧小游戏排行榜 ----------
// V2.7 调整了拍蒜分值 / 进度分数换算，并修复排行榜「同玩家只有一条记录」的旧逻辑（改为每局一条、取前五），旧榜不可比。
// 版本记在 db.arcadeRule 里：老数据没有这个字段（视为 0），启动时把所有厨房的 k.arcade 清空一次并立刻落盘；
// 之后再重启版本号相同就不会再清。旧数据先拍一份快照，万一要查旧榜还能从 backups/ 里翻。
const ARCADE_RULE = 3;
function migrateArcadeRule() {
  if (Number(db.arcadeRule || 0) >= ARCADE_RULE) return false;
  let wiped = 0;
  for (const code of Object.keys(db.kitchens)) {
    const k = db.kitchens[code];
    if (!k || typeof k !== 'object') continue;
    if (k.arcade && typeof k.arcade === 'object' && Object.keys(k.arcade).length) wiped++;
    k.arcade = {};
  }
  db.arcadeRule = ARCADE_RULE;
  if (wiped > 0) snapshot(`arcade-rule-${ARCADE_RULE}`);
  flush();
  console.log(`arcade boards reset by rule v${ARCADE_RULE}, wiped ${wiped} kitchens`);
  return true;
}
migrateArcadeRule();

// ---------- 备份 / 恢复 ----------
function stampOf(d) {
  const p2 = (n) => String(n).padStart(2, '0');
  // 秒级就够读，但「恢复前快照」常和上一步同一秒，加毫秒免得撞名被跳过
  const p3 = (n) => String(n).padStart(3, '0');
  return `${d.getFullYear()}${p2(d.getMonth() + 1)}${p2(d.getDate())}-` +
    `${p2(d.getHours())}${p2(d.getMinutes())}${p2(d.getSeconds())}${p3(d.getMilliseconds())}`;
}

/** 把当前 DATA_FILE 原样复制一份到 backups/。返回值用于核对，失败返回 null（不影响服务） */
function snapshot(reason) {
  try {
    if (!fs.existsSync(DATA_FILE)) return null;
    const raw = fs.readFileSync(DATA_FILE);
    if (!raw.length) return null;
    const name = `kitchens-${stampOf(new Date())}.json`;
    const file = path.join(BACKUP_DIR, name);
    if (fs.existsSync(file)) return name;          // 同一秒重复触发，别覆盖已有快照
    fs.writeFileSync(file, raw);
    pruneBackups();
    console.log('snapshot', name, reason || '');
    return name;
  } catch (e) {
    console.error('snapshot failed', e.message);
    return null;
  }
}

/** 备份清单（新到旧），顺带标出哪份还能解析 —— 坏快照不能让恢复流程踩进去 */
function listBackups() {
  try {
    return fs.readdirSync(BACKUP_DIR)
      .filter((f) => BACKUP_NAME_RE.test(f))
      .sort()
      .reverse()
      .map((name) => {
        let ok = false, kitchens = 0, bytes = 0, content = 0, mtime = 0;
        try {
          const file = path.join(BACKUP_DIR, name);
          const st = fs.statSync(file);
          bytes = st.size;
          mtime = st.mtimeMs;
          const j = JSON.parse(fs.readFileSync(file, 'utf8'));
          ok = !!(j && typeof j === 'object' && j.kitchens);
          if (ok) {
            const rooms = Object.values(j.kitchens);
            kitchens = rooms.length;
            // 数据体量：同样是 3 间厨房，一份可能满聊天记录，另一份是刚建的空房
            content = rooms.reduce((s, k) => s +
              (Array.isArray(k.dishes) ? k.dishes.length : 0) +
              (Array.isArray(k.orders) ? k.orders.length : 0) +
              (k.chat && Array.isArray(k.chat.items) ? k.chat.items.length : 0), 0);
          }
        } catch (e) { /* ok 保持 false */ }
        return { name, ok, kitchens, bytes, content, mtime };
      });
  } catch (e) {
    return [];
  }
}

function pruneBackups() {
  try {
    const all = fs.readdirSync(BACKUP_DIR).filter((f) => BACKUP_NAME_RE.test(f)).sort();
    while (all.length > BACKUP_KEEP) {
      fs.rmSync(path.join(BACKUP_DIR, all.shift()), { force: true });
    }
  } catch (e) { /* 清理失败不影响主流程 */ }
}

function loadDb() {
  try {
    if (!fs.existsSync(DATA_FILE)) return 'missing';
    const raw = fs.readFileSync(DATA_FILE, 'utf8');
    if (!raw.trim()) return 'bad';
    const parsed = JSON.parse(raw);
    if (!parsed || typeof parsed !== 'object' || !parsed.kitchens || typeof parsed.kitchens !== 'object') {
      return 'bad';
    }
    db = parsed;
    return 'ok';
  } catch (e) {
    console.error('load data failed', e.message);
    return 'bad';
  }
}

/** 从快照恢复全量数据并立刻写回主文件。preferName 给了就只试那一份 */
function restoreFromBackup(preferName) {
  let cands;
  if (preferName) {
    cands = BACKUP_NAME_RE.test(String(preferName)) ? [String(preferName)] : [];
  } else {
    // 不能只取「最近一份」：恢复前的快照常常记录的是残缺状态（比如刚导入一个测试包），
    // 拿它回退会把数据越救越少。选「体量接近历史最丰富」的最近一份。
    const all = listBackups().filter((b) => b.ok);
    if (!all.length) return null;
    const maxScore = Math.max(...all.map((b) => b.content));
    const pick = all.find((b) => b.content >= maxScore * 0.8) || all[0];
    cands = [pick.name].concat(all.filter((b) => b.name !== pick.name).map((b) => b.name));
  }
  for (const name of cands) {
    try {
      const j = JSON.parse(fs.readFileSync(path.join(BACKUP_DIR, name), 'utf8'));
      if (!j || typeof j !== 'object' || !j.kitchens || typeof j.kitchens !== 'object') continue;
      db = j;
      fs.writeFileSync(DATA_FILE, JSON.stringify(db));
      return { name, kitchens: Object.keys(db.kitchens).length };
    } catch (e) { /* 试下一份 */ }
  }
  return null;
}

/** 厨房数骤降多半是代码写坏了：先在日志里喊一声，方便回滚时定位 */
let lastCount = null;
function checkDrop() {
  const n = Object.keys(db.kitchens).length;
  if (lastCount !== null && lastCount >= 2 && n * 2 < lastCount) {
    console.error(`WARN kitchens dropped ${lastCount} -> ${n}, 最近的快照在 backups/`);
  }
  lastCount = n;
}

// ---------- 工具 ----------
const ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
function newCode() {
  let out = '';
  for (let i = 0; i < 6; i++) out += ALPHABET[Math.floor(Math.random() * ALPHABET.length)];
  return out;
}
function nowMs() { return Date.now(); }
function emptyKitchen(code, chefName) {
  return {
    code,
    chefName: chefName || '厨神',
    isOpen: true,
    dishes: [],
    orders: [],
    pantry: emptyPantry(),
    chat: emptyChat(),
    cook: {},
    cookRecords: [],
    // 小游戏成绩：{ 游戏 id: [{name, score, level, at}] }，每局一条，按分数取前五
    arcade: {},
    // 小游戏里喊搭子帮忙：一间厨房同时只挂一条，过一会儿自动作废
    help: null,
    pass: null,
    // 聊天加密用：salt 公开，wrap 是「被口令派生的密钥包起来的聊天密钥」，
    // 服务端存着但读不懂 —— 因此连平台方也看不到聊天内容。
    chatSalt: '',
    chatKeyWrap: '',
    events: [],
    rev: 0,
    createdAt: nowMs()
  };
}
function emptyPantry() {
  return { items: [], updatedAt: 0, updatedBy: '', ping: null };
}

/** 老数据没有 pantry 字段，读的时候补一个空壳，别让客户端拿到 undefined */
function pantryOf(k) {
  if (!k.pantry || !Array.isArray(k.pantry.items)) k.pantry = emptyPantry();
  return k.pantry;
}

/**
 * 小游戏成绩榜。老厨房没有这个字段，读时补空壳。
 * 结构：{ merge: [{ name, score, level, at }], ... }，每局一条、同一玩家可占多条，按分数取前五。
 */
function arcadeOf(k) {
  if (!k.arcade || typeof k.arcade !== 'object' || Array.isArray(k.arcade)) k.arcade = {};
  return k.arcade;
}

/**
 * 求助条：{ from, game, level, at, status: 'wait'|'ok'|'no', by, answeredAt }
 * 一间厨房同时只挂一条 —— 两个人同时刷记录也只会有一条在等，不会互相盖。
 * 没人理 90 秒自动作废（客户端那边等 45 秒就先收摊了，这里只做兜底清场）。
 */
const HELP_TTL = 90_000;
function helpOf(k) {
  const h = k.help;
  if (!h || typeof h !== 'object' || !h.from) return null;
  const at = Number(h.at) || 0;
  if (nowMs() - at > HELP_TTL) {
    k.help = null;
    return null;
  }
  return h;
}

const STOCKS = ['ENOUGH', 'LOW', 'OUT'];

// ---------- 口令（房间钥匙） ----------
// 只存哈希，永不留明文。中文口令必须先做 NFKC 归一化，否则不同输入法给出
// 的全角/半角、带零宽字符的形近字会算出不同结果，两端就对不上。
function normalizePass(p) {
  return String(p || '').normalize('NFKC');
}
function hashPass(pass, salt) {
  const s = salt || crypto.randomBytes(16).toString('hex');
  const h = crypto.scryptSync(normalizePass(pass), s, 32).toString('hex');
  return { salt: s, hash: h };
}
/** 未设口令的厨房一律放行；恒定时间比对，避免时序侧信道 */
function verifyPass(k, pass) {
  if (!k.pass || !k.pass.hash) return true;
  const plain = normalizePass(pass);
  if (!plain) return false;
  let h;
  try { h = crypto.scryptSync(plain, k.pass.salt, 32); } catch (e) { return false; }
  const want = Buffer.from(k.pass.hash, 'hex');
  return h.length === want.length && crypto.timingSafeEqual(h, want);
}
function validPassShape(pass) {
  const p = normalizePass(pass);
  if (!p) return '口令不能为空';
  // 按字符数算，中文一个字算一个
  if ([...p].length > PASS_MAX_LEN) return `口令最多 ${PASS_MAX_LEN} 个字符`;
  return null;
}

/**
 * 口令即房间号。
 * 把归一化后的口令哈希成索引键：谁记得那句话，谁就找得到这间厨房。
 * 房间内部仍用 6 位 code 当存储键，但它不再需要用户看见。
 */
function passKey(pass) {
  const p = normalizePass(pass);
  if (!p) return '';
  return crypto.createHash('sha256').update(p, 'utf8').digest('hex').slice(0, 32);
}

/**
 * 请求带的口令指纹：优先 header，图片之类带不了自定义头的场景退化成查询参数。
 * 指纹 = sha256(NFKC(口令)) 的前 32 位十六进制，和 pass.key 同一算法，
 * 所以比对是 O(1) 字符串比较 —— 轮询每 2 秒一次，绝不能再跑 scrypt。
 */
function requestPassKey(req, url) {
  return String(req.headers['x-pass-key'] || url.searchParams.get('t') || '').trim().toLowerCase();
}

/**
 * 数据门禁。返回 null 表示放行，否则返回要回给客户端的错误体。
 * 之前只有 UI 门禁：知道 6 位码的人直接 curl 就能读走菜单、订单和聊天，甚至删单。
 * - 没设口令的老厨房：放行（迁移期兼容）
 * - 只有 hash 没有索引键：要求先走一次 /open 或 /unlock 把索引补上，不回数据
 */
function checkPass(k, req, url) {
  if (!k.pass || !k.pass.hash) return null;
  if (!k.pass.key) return { error: 'pass_migrate', message: '这间厨房要重新进一次' };
  const got = requestPassKey(req, url);
  if (!got) return { error: 'pass_required', message: '这间厨房认口令' };
  const want = String(k.pass.key);
  const a = Buffer.from(got);
  const b = Buffer.from(want);
  // 定长比较，避免逐字符短路泄露前缀
  if (a.length !== b.length) return { error: 'bad_pass', message: '口令不对' };
  return crypto.timingSafeEqual(a, b) ? null : { error: 'bad_pass', message: '口令不对' };
}

/** 按口令索引键反查厨房。家庭级用量，几十间房遍历一遍比维护两张表更不容易出错 */
function findKitchenByPassKey(key) {
  if (!key) return null;
  for (const code of Object.keys(db.kitchens)) {
    const k = db.kitchens[code];
    if (k && k.pass && k.pass.key === key) return k;
  }
  return null;
}

/** 输入像不像老的 6 位邀请码 —— 只为兜住「口令即房间」之前建的厨房 */
function looksLikeLegacyCode(s) {
  return /^[A-Za-z0-9]{6}$/.test(String(s || '').trim());
}

/** 简易限流：同一 IP 60 秒内最多 30 次失败，防止拿常见口令暴力试房 */
const openFails = new Map();
function tooManyFails(ip) {
  const rec = openFails.get(ip);
  if (!rec) return false;
  if (Date.now() - rec.at > 60_000) { openFails.delete(ip); return false; }
  return rec.n >= 30;
}
function noteFail(ip) {
  const rec = openFails.get(ip);
  if (!rec || Date.now() - rec.at > 60_000) openFails.set(ip, { n: 1, at: Date.now() });
  else { rec.n += 1; rec.at = Date.now(); }
}

// ---------- 聊天 ----------
function emptyChat() {
  return { seq: 0, items: [] };
}
function chatOf(k) {
  if (!k.chat || !Array.isArray(k.chat.items)) k.chat = emptyChat();
  return k.chat;
}
/** 溢出的消息按行追加到归档文件，主文件只留最近 400 条 */
function appendArchive(code, items) {
  if (!items.length) return;
  try {
    const lines = items.map((m) => JSON.stringify(m)).join('\n') + '\n';
    fs.appendFileSync(path.join(CHAT_ARCHIVE_DIR, code + '.jsonl'), lines);
  } catch (e) {
    console.error('chat archive failed', e.message);
  }
}

// ---------- 聊天长轮询 ----------
// 后台守候服务挂着 GET /chat?after=N&wait=20：没新消息就先不回，有新消息立刻回。
// 这样锁屏时也能秒级收到提醒，不用靠固定间隔盲轮询。等待者只在内存里，超时/断开自动清理。
const CHAT_WAIT_MAX = 25;
const chatWaiters = new Map(); // 厨房 code -> Set<waiter>

function waitChat(k, res, after, limit, waitSec) {
  let set = chatWaiters.get(k.code);
  if (!set) { set = new Set(); chatWaiters.set(k.code, set); }
  const w = { after, limit, res, done: false, timer: null };
  const remove = () => {
    if (w.timer) { clearTimeout(w.timer); w.timer = null; }
    const s = chatWaiters.get(k.code);
    if (s) { s.delete(w); if (!s.size) chatWaiters.delete(k.code); }
  };
  w.reply = (payload) => {
    if (w.done) return;
    w.done = true;
    remove();
    try { send(res, 200, payload); } catch (e) { /* 连接已断，忽略 */ }
  };
  set.add(w);
  w.timer = setTimeout(() => {
    // 超时回一个空列表：客户端拿到最新 seq 后会立刻重新挂上
    w.reply({ ok: true, seq: chatOf(k).seq, items: [] });
  }, waitSec * 1000);
  res.on('close', () => {
    if (w.done) return;
    w.done = true;
    remove();
  });
}

/** 有新消息了：把正在等这间厨房的长轮询请求立刻叫醒 */
function wakeChatWaiters(k) {
  const set = chatWaiters.get(k.code);
  if (!set || !set.size) return;
  const c = chatOf(k);
  for (const w of Array.from(set)) {
    if (w.done) continue;
    const items = c.items.filter((m) => m.seq > w.after).slice(-w.limit);
    if (!items.length) continue;
    w.reply({ ok: true, seq: c.seq, items });
  }
}

// ---------- 做菜过程 ----------
function cookOf(k) {
  if (!k.cook || typeof k.cook !== 'object') k.cook = {};
  return k.cook;
}
/** 只回传没结束的做菜过程，做的菜结束就把状态清掉，别让 payload 一直长 */
function activeCook(k) {
  const out = {};
  const c = cookOf(k);
  for (const id of Object.keys(c)) {
    if (c[id] && !c[id].done) out[id] = c[id];
  }
  return out;
}

// ---------- 额度统计 ----------
// 平台真实配额服务端读不到，这里只统计自己的用量。重启后计数清零。
const bootAt = nowMs();
let reqCount = 0;
const reqByDay = {};
function countReq() {
  reqCount += 1;
  const d = new Date();
  const key = d.getFullYear() + '-' + (d.getMonth() + 1) + '-' + d.getDate();
  reqByDay[key] = (reqByDay[key] || 0) + 1;
}
function dirBytes(dir) {
  let total = 0, count = 0;
  try {
    for (const f of fs.readdirSync(dir)) {
      try {
        const st = fs.statSync(path.join(dir, f));
        if (st.isFile()) { total += st.size; count += 1; }
      } catch (e) { /* skip */ }
    }
  } catch (e) { /* dir missing */ }
  return { bytes: total, count };
}


const PHOTO_REF_RE = /\/api\/photos\/([A-Za-z0-9._-]+)/g;
/** 一间厨房的数据里引用到的所有照片文件名 */
function photoRefsIn(obj) {
  const out = new Set();
  let s = '';
  try { s = JSON.stringify(obj || {}); } catch (e) { return out; }
  let m;
  PHOTO_REF_RE.lastIndex = 0;
  while ((m = PHOTO_REF_RE.exec(s))) out.add(m[1]);
  return out;
}
/** 厨房最近一次动静的时间（用于管理台排序/判断哪些是僵尸厨房） */
function lastActiveAt(k) {
  let max = Number(k.createdAt) || 0;
  const limit = nowMs() + 86400000;
  const take = (v) => { v = Number(v) || 0; if (v > max && v <= limit) max = v; };
  for (const e of (k.events || [])) take(e && e.at);
  for (const o of (k.orders || [])) take(o && (o.at || o.createdAt));
  const c = k.chat || {};
  for (const m of (c.items || [])) take(m && m.at);
  try { for (const list of Object.values(k.arcade || {})) for (const e of (list || [])) take(e && e.at); } catch (e) {}
  if (k.pantry) take(k.pantry.updatedAt);
  return max;
}
/** 管理台列表里一间厨房的摘要（不含口令等敏感字段） */
function kitchenStats(code, k) {
  const photos = photoRefsIn(k);
  let photoBytes = 0;
  for (const f of photos) {
    try { photoBytes += fs.statSync(path.join(PHOTO_DIR, f)).size; } catch (e) {}
  }
  let bytes = 0;
  try { bytes = Buffer.byteLength(JSON.stringify(k), 'utf8'); } catch (e) {}
  const c = chatOf(k);
  const arcadeObj = (k.arcade && typeof k.arcade === 'object' && !Array.isArray(k.arcade)) ? k.arcade : {};
  const arcadeCount = Object.values(arcadeObj).reduce((n, arr) => n + (Array.isArray(arr) ? arr.length : 0), 0);
  return {
    code,
    chefName: String(k.chefName || ''),
    isOpen: k.isOpen !== false,
    hasPass: !!(k.pass && k.pass.hash),
    createdAt: Number(k.createdAt) || 0,
    lastActiveAt: lastActiveAt(k),
    rev: Number(k.rev) || 0,
    dishes: (k.dishes || []).length,
    orders: (k.orders || []).length,
    chatCount: c.seq,
    chatKept: c.items.length,
    arcade: arcadeCount,
    pantryItems: (k.pantry && Array.isArray(k.pantry.items)) ? k.pantry.items.length : 0,
    photos: photos.size,
    photoBytes,
    bytes
  };
}
/** 删一间厨房，并顺手清掉只被它引用的照片与聊天归档（别的厨房还在用的照片不动） */
function purgeKitchenData(code) {
  const k = db.kitchens[code];
  if (!k) return null;
  const refs = photoRefsIn(k);
  delete db.kitchens[code];
  try { fs.rmSync(path.join(CHAT_ARCHIVE_DIR, code + '.jsonl'), { force: true }); } catch (e) {}
  const still = new Set();
  for (const c2 of Object.keys(db.kitchens)) {
    const other = db.kitchens[c2];
    if (other && typeof other === 'object') for (const f of photoRefsIn(other)) still.add(f);
  }
  let removedPhotos = 0;
  for (const f of refs) {
    if (still.has(f)) continue;
    try { fs.rmSync(path.join(PHOTO_DIR, f), { force: true }); removedPhotos++; } catch (e) {}
  }
  try { fs.rmSync(path.join(PHOTO_DIR, code), { recursive: true, force: true }); } catch (e) {}
  return { removedPhotos };
}

/** 客户端推上来的食材清单统一过一遍：限长、限条数、字段兜底 */
function normalizePantry(p, ping) {
  return {
    items: (Array.isArray(p.items) ? p.items : [])
      .slice(0, 60)
      .map((it) => ({
        id: String(it.id || ('i' + Math.random().toString(36).slice(2, 9))).slice(0, 24),
        name: String(it.name || '').trim().slice(0, 16),
        note: String(it.note || '').slice(0, 24),
        stock: STOCKS.includes(it.stock) ? it.stock : 'ENOUGH',
        updatedAt: Number(it.updatedAt) || nowMs()
      }))
      .filter((it) => it.name),
    updatedAt: Number(p.updatedAt) || nowMs(),
    updatedBy: String(p.updatedBy || '').slice(0, 12),
    // 提醒记录保留原样：吃货那边还要显示「什么时候催过」
    ping: ping || null
  };
}

function bump(k, type, orderId) {
  k.rev += 1;
  k.events.push({ type, orderId: orderId || null, at: nowMs(), rev: k.rev });
  if (k.events.length > 300) k.events = k.events.slice(-300);
  save();
}

function send(res, status, obj) {
  const body = JSON.stringify(obj);
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Cache-Control': 'no-store',
    'Access-Control-Allow-Origin': '*',
    'Access-Control-Allow-Headers': 'content-type, x-pass-key, x-admin-token',
    'Access-Control-Allow-Methods': 'GET,POST,DELETE,OPTIONS'
  });
  res.end(body);
}

function readBody(req) {
  return new Promise((resolve) => {
    let raw = '';
    req.on('data', (c) => {
      raw += c;
      if (raw.length > 2_000_000) req.destroy();
    });
    req.on('end', () => {
      if (!raw) return resolve({});
      try { resolve(JSON.parse(raw)); } catch (e) { resolve({}); }
    });
  });
}

function publicKitchen(k) {
  // hasPass 必须跟着 kitchen 一起走：客户端每 2 秒拉一次状态，
  // 缺了这个字段就会把本机「已上锁」的记忆覆盖成「没上锁」。
  return { code: k.code, chefName: k.chefName, isOpen: k.isOpen, hasPass: !!(k.pass && k.pass.hash) };
}

// ---------- 路由 ----------
const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, 'http://localhost');
  const parts = url.pathname.split('/').filter(Boolean);
  countReq();

  if (req.method === 'OPTIONS') return send(res, 204, {});

  // 健康检查
  if (url.pathname === '/api/health') {
    return send(res, 200, {
      ok: true,
      kitchens: Object.keys(db.kitchens).length,
      now: nowMs(),
      // 部署后核对线上版本用：arcadeRule 应为 3；chatWaitMax>0 表示支持聊天长轮询
      arcadeRule: ARCADE_RULE,
      chatWaitMax: CHAT_WAIT_MAX,
      // 部署后核对数据用：dataState=restored 说明启动时从快照救回过
      dataState,
      restoredFrom,
      backups: listBackups().filter((b) => b.ok).length
    });
  }

  // ---------- 运维/管理台：备份 / 导出 / 恢复 / 厨房管理 ----------
  // 令牌来自 ADMIN_TOKEN 环境变量，或同目录 admin.key（本地生成、随部署上传、不进仓库）。
  // 两者都没有时这些接口关闭；跨厨房的全量数据不能靠一个公开接口裸露出去。
  if (url.pathname.startsWith('/api/admin/') && url.pathname !== '/api/admin/purge-legacy') {
    const sub = url.pathname.slice('/api/admin/'.length);
    const body = req.method === 'POST' ? await readBody(req) : {};
    if (!ADMIN_TOKEN) {
      return send(res, 403, { ok: false, error: 'admin_disabled', message: '这个环境没配管理令牌（ADMIN_TOKEN 或 admin.key），管理接口已关闭' });
    }
    if (!adminTokenOk(req, body)) {
      return send(res, 403, { ok: false, error: 'bad_admin_token', message: '管理令牌不对' });
    }
    // GET /api/admin/backups —— 快照清单
    if (sub === 'backups' && req.method === 'GET') {
      return send(res, 200, {
        ok: true, dataState, restoredFrom,
        kitchens: Object.keys(db.kitchens).length,
        items: listBackups()
      });
    }
    // POST /api/admin/snapshot —— 手动拍一张（部署/改代码前先调一次最稳）
    if (sub === 'snapshot' && req.method === 'POST') {
      flush(); // 先把内存里的最新状态落盘，快照才不会缺刚发生的变化
      const name = snapshot('manual');
      return send(res, 200, { ok: !!name, name, items: listBackups().length });
    }
    // GET /api/admin/export —— 全量导出，落成文件就是备份
    if (sub === 'export' && req.method === 'GET') {
      return send(res, 200, {
        ok: true, version: 1, exportedAt: nowMs(),
        kitchens: Object.keys(db.kitchens).length, db
      });
    }
    // POST /api/admin/restore —— 全量恢复（body 可以是导出包，或是 {name} 指向某份快照）
    if (sub === 'restore' && req.method === 'POST') {
      flush();
      const before = snapshot('before-restore');
      if (body.name) {
        const hit = restoreFromBackup(body.name);
        if (!hit) return send(res, 400, { ok: false, error: 'bad_snapshot' });
        return send(res, 200, { ok: true, from: hit.name, kitchens: hit.kitchens, snapshot: before });
      }
      const payload = body.db || (body.kitchens ? body : null);
      if (!payload || typeof payload !== 'object' || !payload.kitchens || typeof payload.kitchens !== 'object') {
        return send(res, 400, { ok: false, error: 'bad_payload' });
      }
      db = payload;
      flush();
      return send(res, 200, { ok: true, kitchens: Object.keys(db.kitchens).length, snapshot: before });
    }
    // POST /api/admin/reset-arcade —— 手动清空所有厨房的小游戏排行榜（分数机制改版时配套用；正常启动也会自动迁移一次）
    if (sub === 'reset-arcade' && req.method === 'POST') {
      flush();
      const before = snapshot('before-reset-arcade');
      let wiped = 0;
      for (const code of Object.keys(db.kitchens)) {
        const k = db.kitchens[code];
        if (!k || typeof k !== 'object') continue;
        if (k.arcade && typeof k.arcade === 'object' && Object.keys(k.arcade).length) wiped++;
        k.arcade = {};
      }
      db.arcadeRule = ARCADE_RULE;
      flush();
      return send(res, 200, { ok: true, wiped, snapshot: before });
    }
    // GET /api/admin/kitchens —— 全部厨房概览（管理台首页）
    if (sub === 'kitchens' && req.method === 'GET') {
      const items = Object.keys(db.kitchens).map((code) => {
        const k = db.kitchens[code];
        if (!k || typeof k !== 'object') return { code, broken: true, bytes: 0 };
        return kitchenStats(code, k);
      }).sort((a, b) => (b.lastActiveAt || 0) - (a.lastActiveAt || 0));
      let dataBytes = 0;
      try { dataBytes = fs.statSync(DATA_FILE).size; } catch (e) {}
      const photos = dirBytes(PHOTO_DIR);
      const archive = dirBytes(CHAT_ARCHIVE_DIR);
      const today = new Date();
      const dayKey = today.getFullYear() + '-' + (today.getMonth() + 1) + '-' + today.getDate();
      return send(res, 200, {
        ok: true,
        now: nowMs(),
        totals: {
          kitchens: Object.keys(db.kitchens).length,
          dataBytes,
          photoBytes: photos.bytes,
          photoCount: photos.count,
          archiveBytes: archive.bytes,
          requestsToday: reqByDay[dayKey] || 0,
          requestsSinceBoot: reqCount,
          uptimeHours: Number(((nowMs() - bootAt) / 3600000).toFixed(1)),
          backups: listBackups().filter((b) => b.ok).length,
          arcadeRule: ARCADE_RULE
        },
        items
      });
    }
    // GET /api/admin/kitchen/:code —— 单间厨房详情（内容审阅；口令哈希不外露）
    const mDetail = sub.match(/^kitchen\/([A-Za-z0-9]+)$/);
    if (mDetail && req.method === 'GET') {
      const code = mDetail[1].toUpperCase();
      const k = db.kitchens[code];
      if (!k || typeof k !== 'object') return send(res, 404, { ok: false, error: 'kitchen_not_found' });
      let detail;
      try { detail = JSON.parse(JSON.stringify(k)); } catch (e) { detail = Object.assign({}, k); }
      detail.pass = k.pass ? { hasPass: true } : null;
      return send(res, 200, { ok: true, stats: kitchenStats(code, k), kitchen: detail });
    }
    // POST /api/admin/kitchen/:code/purge {confirmCode} —— 管理台删厨房（先拍快照，再删数据与照片）
    const mPurge = sub.match(/^kitchen\/([A-Za-z0-9]+)\/purge$/);
    if (mPurge && req.method === 'POST') {
      const code = mPurge[1].toUpperCase();
      const k = db.kitchens[code];
      if (!k || typeof k !== 'object') return send(res, 404, { ok: false, error: 'kitchen_not_found' });
      if (String(body.confirmCode || '').trim().toUpperCase() !== code) {
        return send(res, 400, { ok: false, error: 'confirm_mismatch', message: '需要把厨房码再输一遍确认' });
      }
      flush(); // 确保快照里是删之前的最新状态（含刚发生、还没落盘的改动）
      const before = snapshot('before-purge-' + code);
      const r = purgeKitchenData(code);
      flush();
      return send(res, 200, {
        ok: true, removed: code, removedPhotos: (r && r.removedPhotos) || 0,
        snapshot: before, remained: Object.keys(db.kitchens).length
      });
    }
    return send(res, 404, { ok: false, error: 'not_found' });
  }

  // POST /api/admin/purge-legacy —— 迁移期一次性：清掉「口令即房间」之前建的厨房
  // 只删没有 pass.key 的老房，新架构建的厨房一律不动（误调也伤不到现在的数据）。
  if (url.pathname === '/api/admin/purge-legacy' && req.method === 'POST') {
    const body = await readBody(req);
    // 清库不能拿一个写在开源代码里的固定字符串当钥匙：要 ADMIN_TOKEN 或 admin.key。
    if (!ADMIN_TOKEN) {
      return send(res, 403, { ok: false, error: 'admin_disabled', message: '这个环境没配管理令牌，清库接口已关闭' });
    }
    if (!adminTokenOk(req, body)) {
      return send(res, 403, { ok: false, error: 'bad_admin_token', message: '管理令牌不对' });
    }
    const doomed = Array.isArray(body.codes)
      // 指定了码就只动这几间（清理自己建的测试房用）
      ? body.codes.map((c) => String(c || '').toUpperCase()).filter((c) => db.kitchens[c])
      : Object.keys(db.kitchens).filter((code) => {
        const k = db.kitchens[code];
        return k && !(k.pass && k.pass.key);
      });
    for (const code of doomed) purgeKitchenData(code);
    flush();
    return send(res, 200, {
      ok: true, removed: doomed.length, remained: Object.keys(db.kitchens).length, codes: doomed
    });
  }

  // 落地页
  if (url.pathname === '/' && req.method === 'GET') {
    res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
    return res.end(landing());
  }

  // 管理台页面（/admin?sharecode=...）；页面本身不含数据，全部走 /api/admin/* 且要令牌
  if (url.pathname === '/admin' && req.method === 'GET') {
    try {
      const html = fs.readFileSync(path.join(__dirname, 'admin.html'), 'utf8');
      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store' });
      return res.end(html);
    } catch (e) {
      return send(res, 500, { ok: false, error: 'admin_page_missing', message: 'admin.html 没找到' });
    }
  }

  // GET /api/photos/:file —— 菜品照片（开发模式下上传的）
  if (parts[0] === 'api' && parts[1] === 'photos' && parts[2] && req.method === 'GET') {
    const name = String(parts[2]).replace(/[^A-Za-z0-9._-]/g, '');
    const file = path.join(PHOTO_DIR, name);
    if (!name || !file.startsWith(PHOTO_DIR) || !fs.existsSync(file)) {
      return send(res, 404, { ok: false, error: 'photo_not_found' });
    }
    res.writeHead(200, {
      'Content-Type': 'image/jpeg',
      'Cache-Control': 'public, max-age=31536000, immutable'
    });
    return fs.createReadStream(file).pipe(res);
  }

  // POST /api/kitchen —— 开一间厨房。口令是必填的：现在口令就是这间房的号
  if (url.pathname === '/api/kitchen' && req.method === 'POST') {
    const body = await readBody(req);
    const shapeErr = validPassShape(body.pass);
    if (shapeErr) return send(res, 400, { ok: false, error: 'bad_pass', message: shapeErr });

    const key = passKey(body.pass);
    const taken = findKitchenByPassKey(key);
    if (taken) {
      return send(res, 409, {
        ok: false, error: 'pass_taken', message: '这句话已经有人用了，换一句更好记的'
      });
    }

    let code = (body.code || '').toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 6);
    if (code.length !== 6) {
      let tries = 0;
      do { code = newCode(); tries++; } while (db.kitchens[code] && tries < 50);
    }
    if (db.kitchens[code]) return send(res, 409, { ok: false, error: 'code_taken' });
    const kk = emptyKitchen(code, body.chefName);
    kk.pass = { ...hashPass(body.pass), key };
    db.kitchens[code] = kk;
    save();
    return send(res, 200, { ok: true, code, kitchen: publicKitchen(kk), hasPass: true });
  }

  // POST /api/kitchen/open —— 用一句口令找厨房，找到就等于验过钥匙了
  if (url.pathname === '/api/kitchen/open' && req.method === 'POST') {
    const body = await readBody(req);
    const ip = (req.socket.remoteAddress || '').replace(/^::ffff:/, '');
    if (tooManyFails(ip)) {
      return send(res, 429, { ok: false, error: 'too_many', message: '试太多次了，等一分钟再来' });
    }

    const raw = String(body.pass || '').trim();
    if (!raw) return send(res, 400, { ok: false, error: 'empty_pass', message: '口令不能为空' });

    let k = findKitchenByPassKey(passKey(raw));

    // 兜底一：口令即房间之前建的厨房只有哈希、没有索引键。
    // 逐间验一次（家庭级几十间，最坏几百毫秒），验过就顺手把索引补上，下次直接命中。
    if (!k) {
      for (const code of Object.keys(db.kitchens)) {
        const cand = db.kitchens[code];
        if (!cand || !cand.pass || !cand.pass.hash || cand.pass.key) continue;
        if (verifyPass(cand, raw)) {
          cand.pass.key = passKey(raw);
          save();
          k = cand;
          break;
        }
      }
    }

    // 兜底二：口令即房间之前建的厨房，用户手里只有 6 位码
    if (!k && looksLikeLegacyCode(raw)) {
      const legacy = db.kitchens[raw.toUpperCase()];
      if (legacy && !(legacy.pass && legacy.pass.hash)) k = legacy;
    }

    if (!k) {
      noteFail(ip);
      return send(res, 404, { ok: false, error: 'kitchen_not_found', message: '没找到用这句口令的厨房' });
    }
    return send(res, 200, {
      ok: true,
      code: k.code,
      kitchen: publicKitchen(k),
      hasPass: !!(k.pass && k.pass.hash)
    });
  }

  // /api/kitchen/:code/...
  if (parts[0] === 'api' && parts[1] === 'kitchen' && parts[2]) {
    const code = parts[2].toUpperCase();
    const k = db.kitchens[code];
    if (!k) return send(res, 404, { ok: false, error: 'kitchen_not_found' });

    // 门禁：除了「进门校验」和「改口令」这两条自带口令证明的，其余一律要指纹。
    // 数据接口和写接口都要 —— 只锁读不锁写等于没锁。
    const selfProven = parts[3] === 'unlock' || parts[3] === 'pass';
    if (!selfProven) {
      const deny = checkPass(k, req, url);
      if (deny) return send(res, 401, { ok: false, ...deny });
    }

    // GET /api/kitchen/:code?since=n
    if (parts.length === 3 && req.method === 'GET') {
      const since = Number(url.searchParams.get('since') || 0);
      return send(res, 200, {
        ok: true,
        rev: k.rev,
        kitchen: publicKitchen(k),
        dishes: k.dishes,
        orders: k.orders,
        pantry: pantryOf(k),
        // 小游戏成绩一起带回来：每 2 秒的轮询本来就是全量小数据，多这点可以忽略
        arcade: arcadeOf(k),
        // 小游戏求助条：几十个字节，同样跟着轮询走
        help: helpOf(k),
        // 只回消息序号，不回内容：聊天走独立接口，避免 2 秒轮询把聊天记录反复刷下来
        chatSeq: chatOf(k).seq,
        cook: activeCook(k),
        hasPass: !!(k.pass && k.pass.hash),
        events: k.events.filter((e) => e.rev > since)
      });
    }

    // POST /api/kitchen/:code/unlock  {pass}  —— 进门校验口令
    // 只做「门禁」：校验通过后客户端本地记住已解锁，后续接口不再逐条校验。
    if (parts[3] === 'unlock' && parts.length === 4 && req.method === 'POST') {
      const body = await readBody(req);
      if (!verifyPass(k, body.pass)) {
        return send(res, 401, { ok: false, error: 'bad_pass', message: '口令不对' });
      }
      // 老厨房只有哈希没有索引键：这次校验通过正好把索引补上，
      // 之后这个房间的每条请求才能走指纹比对（否则一律 pass_migrate）
      if (k.pass && k.pass.hash && !k.pass.key) {
        k.pass.key = passKey(body.pass);
        save();
      }
      return send(res, 200, { ok: true, hasPass: !!(k.pass && k.pass.hash) });
    }

    // POST /api/kitchen/:code/pass  {pass, oldPass}  —— 设置/修改口令
    if (parts[3] === 'pass' && parts.length === 4 && req.method === 'POST') {
      const body = await readBody(req);
      if (k.pass && k.pass.hash && !verifyPass(k, body.oldPass)) {
        return send(res, 401, { ok: false, error: 'bad_old_pass', message: '原口令不对' });
      }
      const err = validPassShape(body.pass);
      if (err) return send(res, 400, { ok: false, error: 'bad_pass', message: err });
      // 改口令 = 换门牌号，得确认新号没被别人占
      const newKey = passKey(body.pass);
      const taken = findKitchenByPassKey(newKey);
      if (taken && taken.code !== k.code) {
        return send(res, 409, {
          ok: false, error: 'pass_taken', message: '这句话已经有人用了，换一句'
        });
      }
      k.pass = { ...hashPass(body.pass), key: newKey };
      bump(k, 'pass_changed');
      return send(res, 200, { ok: true, rev: k.rev });
    }

    // GET /api/kitchen/:code/chat-key —— 取聊天密钥的盐与被口令包住的密文
    // 这两个都不是秘密：盐是公开的派生参数，wrap 用口令派生的 KEK 加密，
    // 服务端（和拿到数据文件的人）既解不开它，也解不开任何一条消息。
    if (parts[3] === 'chat-key' && parts.length === 4 && req.method === 'GET') {
      return send(res, 200, { ok: true, salt: k.chatSalt || '', wrap: k.chatKeyWrap || '' });
    }

    // POST /api/kitchen/:code/chat-key  {salt, wrap}
    // 首次建房时客户端生成聊天密钥并塞进来；改口令时用新 KEK 重新包一次（历史消息仍可读）
    if (parts[3] === 'chat-key' && parts.length === 4 && req.method === 'POST') {
      const body = await readBody(req);
      const salt = String(body.salt || '').trim();
      const wrap = String(body.wrap || '').trim();
      if (!/^[A-Za-z0-9+/=]{8,64}$/.test(salt)) return send(res, 400, { ok: false, error: 'bad_salt' });
      if (!/^[A-Za-z0-9+/=]{16,400}$/.test(wrap)) return send(res, 400, { ok: false, error: 'bad_wrap' });
      k.chatSalt = salt;
      k.chatKeyWrap = wrap;
      save();
      return send(res, 200, { ok: true });
    }

    // GET /api/kitchen/:code/chat?after=<seq>&limit=50  —— 增量拉聊天
    if (parts[3] === 'chat' && parts.length === 4 && req.method === 'GET') {
      const c = chatOf(k);
      const after = Number(url.searchParams.get('after') || 0);
      const limit = Math.max(1, Math.min(200, Number(url.searchParams.get('limit') || 50)));
      const waitSec = Math.max(0, Math.min(CHAT_WAIT_MAX, Math.floor(Number(url.searchParams.get('wait') || 0))));
      const items = c.items.filter((m) => m.seq > after).slice(-limit);
      if (waitSec > 0 && items.length === 0) {
        // 没有新消息就先挂着等，有新消息立刻回；超过 waitSec 回空列表
        waitChat(k, res, after, limit, waitSec);
        return;
      }
      return send(res, 200, { ok: true, seq: c.seq, items });
    }

    // POST /api/kitchen/:code/chat  {msg:{from,text,kind,photo,at}}
    if (parts[3] === 'chat' && parts.length === 4 && req.method === 'POST') {
      const body = await readBody(req);
      const m = body.msg || {};
      const kind = CHAT_KINDS.includes(m.kind) ? m.kind : 'text';
      // 密文优先：有 enc 就一个字都不留明文，服务端只当搬运工
      const enc = typeof m.enc === 'string' ? m.enc.trim().slice(0, CHAT_ENC_MAX) : '';
      const text = enc ? '' : String(m.text || '').slice(0, CHAT_TEXT_MAX);
      const photo = kind === 'image' && typeof m.photo === 'string' && /^\/api\/photos\/[A-Za-z0-9._-]+$/.test(m.photo)
        ? m.photo : null;
      if (kind === 'image' && !photo) return send(res, 400, { ok: false, error: 'bad_photo' });
      if (kind !== 'image' && !enc && !text.trim()) return send(res, 400, { ok: false, error: 'empty_text' });

      const c = chatOf(k);
      const msg = {
        seq: ++c.seq,
        id: String(m.id || ('m' + nowMs().toString(36))).slice(0, 24),
        from: String(m.from || '有人').slice(0, 12),
        kind,
        enc,
        text,
        photo,
        photoEnc: kind === 'image' && m.photoEnc === true,
        at: Number(m.at) || nowMs()
      };
      c.items.push(msg);
      if (c.items.length > CHAT_KEEP) {
        const overflow = c.items.slice(0, c.items.length - CHAT_KEEP);
        c.items = c.items.slice(-CHAT_KEEP);
        appendArchive(k.code, overflow);
      }
      save();
      wakeChatWaiters(k);
      return send(res, 200, { ok: true, seq: c.seq, msg });
    }

    // POST /api/kitchen/:code/chat/photo  {data: base64 jpeg}
    if (parts[3] === 'chat' && parts[4] === 'photo' && req.method === 'POST') {
      const body = await readBody(req);
      const raw = String(body.data || '');
      if (!raw) return send(res, 400, { ok: false, error: 'empty_photo' });
      let buf;
      try { buf = Buffer.from(raw, 'base64'); } catch (e) { buf = null; }
      if (!buf || buf.length < 200) return send(res, 400, { ok: false, error: 'bad_photo' });
      if (buf.length > CHAT_PHOTO_MAX_BYTES) return send(res, 413, { ok: false, error: 'photo_too_large' });
      const file = 'c' + nowMs().toString(36) + Math.random().toString(36).slice(2, 8) + '.jpg';
      try {
        fs.writeFileSync(path.join(PHOTO_DIR, file), buf);
      } catch (e) {
        return send(res, 500, { ok: false, error: 'write_failed' });
      }
      return send(res, 200, { ok: true, path: '/api/photos/' + file, bytes: buf.length });
    }

    // GET /api/kitchen/:code/usage  —— 开发模式下的额度面板（自统计，非平台配额）
    if (parts[3] === 'usage' && parts.length === 4 && req.method === 'GET') {
      let dataBytes = 0;
      try { dataBytes = fs.statSync(DATA_FILE).size; } catch (e) { /* 还没落盘 */ }
      const photos = dirBytes(PHOTO_DIR);
      const archive = dirBytes(CHAT_ARCHIVE_DIR);
      const c = chatOf(k);
      const kitchenJson = Buffer.byteLength(JSON.stringify(k), 'utf8');
      const today = new Date();
      const dayKey = today.getFullYear() + '-' + (today.getMonth() + 1) + '-' + today.getDate();
      // 按「当前聊天条数 × 单条约 120B」粗估年增长，给个量级而不是假精确
      const estChatYearBytes = Math.round(c.seq * 120 * 365 / Math.max(1, (nowMs() - (k.createdAt || nowMs())) / 86400000));
      return send(res, 200, {
        ok: true,
        dataBytes,
        kitchenBytes: kitchenJson,
        photoBytes: photos.bytes,
        photoCount: photos.count,
        archiveBytes: archive.bytes,
        chatCount: c.seq,
        keptInFile: c.items.length,
        orderCount: k.orders.length,
        dishCount: k.dishes.length,
        requestsToday: reqByDay[dayKey] || 0,
        requestsSinceBoot: reqCount,
        uptimeHours: Number(((nowMs() - bootAt) / 3600000).toFixed(1)),
        estChatYearBytes,
        note: '服务端自统计，不等于托管平台的真实配额'
      });
    }

    // POST /api/kitchen/:code/cook/:orderId/step  {stage, step, combo, heat}
    if (parts[3] === 'cook' && parts[5] === 'step' && req.method === 'POST') {
      const orderId = parts[4];
      const body = await readBody(req);
      const c = cookOf(k);
      const cur = c[orderId] || { orderId, stage: 'PREP', steps: [], combo: 0, heat: 0, done: false, startedAt: nowMs() };
      cur.stage = String(body.stage || cur.stage).slice(0, 12);
      cur.combo = Math.max(0, Math.min(999, Number(body.combo) || 0));
      cur.heat = Math.max(0, Math.min(100, Number(body.heat) || 0));
      if (body.step) {
        cur.steps = (cur.steps || []).concat([{
          name: String(body.step).slice(0, 16),
          at: nowMs()
        }]).slice(-20); // 只留最近 20 步，观看端够看
      }
      cur.updatedAt = nowMs();
      c[orderId] = cur;
      bump(k, 'cook_step', orderId);
      return send(res, 200, { ok: true, rev: k.rev });
    }

    // POST /api/kitchen/:code/cook/:orderId/finish  {score, grade, combo, heat}
    if (parts[3] === 'cook' && parts[5] === 'finish' && req.method === 'POST') {
      const orderId = parts[4];
      const body = await readBody(req);
      const c = cookOf(k);
      const cur = c[orderId] || { orderId, steps: [] };
      const rec = {
        orderId,
        dishName: String(body.dishName || '').slice(0, 20),
        score: Math.max(0, Math.min(100, Number(body.score) || 0)),
        grade: String(body.grade || 'B').slice(0, 2),
        combo: Math.max(0, Math.min(999, Number(body.combo) || 0)),
        heat: Math.max(0, Math.min(100, Number(body.heat) || 0)),
        at: nowMs()
      };
      cur.done = true;
      cur.finishedAt = nowMs();
      cur.result = rec;
      c[orderId] = cur;
      k.cookRecords = (k.cookRecords || []).concat([rec]).slice(-50);
      bump(k, 'cook_done', orderId);
      return send(res, 200, { ok: true, rev: k.rev, record: rec });
    }

    // POST /api/kitchen/:code/dish  {dish}
    if (parts[3] === 'dish' && parts.length === 4 && req.method === 'POST') {
      const body = await readBody(req);
      const d = body.dish;
      if (!d || !d.id) return send(res, 400, { ok: false, error: 'bad_dish' });
      const i = k.dishes.findIndex((x) => x.id === d.id);
      if (i >= 0) k.dishes[i] = d; else k.dishes.push(d);
      bump(k, 'menu_changed');
      return send(res, 200, { ok: true, rev: k.rev });
    }

    // POST /api/kitchen/:code/dish/:id/delete
    if (parts[3] === 'dish' && parts[5] === 'delete' && req.method === 'POST') {
      k.dishes = k.dishes.filter((x) => x.id !== parts[4]);
      bump(k, 'menu_changed');
      return send(res, 200, { ok: true, rev: k.rev });
    }

    // POST /api/kitchen/:code/photo  {data: base64 jpeg}  —— 开发模式下的云端配图
    if (parts[3] === 'photo' && parts.length === 4 && req.method === 'POST') {
      const body = await readBody(req);
      const raw = String(body.data || '');
      if (!raw) return send(res, 400, { ok: false, error: 'empty_photo' });
      let buf;
      try { buf = Buffer.from(raw, 'base64'); } catch (e) { buf = null; }
      if (!buf || buf.length < 200) return send(res, 400, { ok: false, error: 'bad_photo' });
      if (buf.length > PHOTO_MAX_BYTES) return send(res, 413, { ok: false, error: 'photo_too_large' });
      const file = 'p' + nowMs().toString(36) + Math.random().toString(36).slice(2, 8) + '.jpg';
      try {
        fs.writeFileSync(path.join(PHOTO_DIR, file), buf);
      } catch (e) {
        return send(res, 500, { ok: false, error: 'write_failed' });
      }
      return send(res, 200, { ok: true, path: '/api/photos/' + file, bytes: buf.length });
    }

    // POST /api/kitchen/:code/order  {order}
    if (parts[3] === 'order' && parts.length === 4 && req.method === 'POST') {
      const body = await readBody(req);
      const o = body.order;
      if (!o || !Array.isArray(o.items) || o.items.length === 0) {
        return send(res, 400, { ok: false, error: 'bad_order' });
      }
      if (k.orders.some((x) => x.id === o.id)) {
        return send(res, 200, { ok: true, rev: k.rev, duplicate: true });
      }
      k.orders.push({
        id: o.id || ('o' + nowMs().toString(36)),
        items: o.items,
        note: o.note || '',
        total: Number(o.total || 0),
        status: 'PENDING',
        rejectReason: null,
        createdAt: o.createdAt || nowMs(),
        fromName: o.fromName || '吃货',
        handledAt: null
      });
      bump(k, 'new_order', o.id);
      return send(res, 200, { ok: true, rev: k.rev, id: o.id });
    }

    // POST /api/kitchen/:code/order/:id/delete  —— 开发模式下删单，另一端收到事件后一起删
    if (parts[3] === 'order' && parts[5] === 'delete' && req.method === 'POST') {
      const id = parts[4];
      const before = k.orders.length;
      k.orders = k.orders.filter((x) => x.id !== id);
      if (k.orders.length === before) {
        return send(res, 404, { ok: false, error: 'order_not_found' });
      }
      bump(k, 'order_deleted', id);
      return send(res, 200, { ok: true, rev: k.rev });
    }

    // POST /api/kitchen/:code/order/:id/:action
    if (parts[3] === 'order' && parts[5] && req.method === 'POST') {
      const id = parts[4];
      const action = parts[5];
      const o = k.orders.find((x) => x.id === id);
      if (!o) return send(res, 404, { ok: false, error: 'order_not_found' });
      const body = await readBody(req);
      if (action === 'accept') {
        o.status = 'ACCEPTED';
        o.handledAt = nowMs();
        bump(k, 'accepted', id);
      } else if (action === 'reject') {
        o.status = 'REJECTED';
        o.rejectReason = (body.reason || '今天做不了这道菜').slice(0, 40);
        o.handledAt = nowMs();
        bump(k, 'rejected', id);
      } else if (action === 'done') {
        o.status = 'DONE';
        bump(k, 'done', id);
      } else if (action === 'review') {
        if (o.status !== 'DONE') return send(res, 409, { ok: false, error: 'not_done' });
        const stars = Math.max(1, Math.min(5, Number(body.stars) || 5));
        o.stars = stars;
        o.reviewText = String(body.text || '').slice(0, 60);
        o.reviewedAt = nowMs();
        bump(k, 'reviewed', id);
      } else {
        return send(res, 400, { ok: false, error: 'bad_action' });
      }
      return send(res, 200, { ok: true, rev: k.rev });
    }

    // POST /api/kitchen/:code/help  {from, game, level}  —— 小游戏挂了，喊搭子来救一局
    if (parts[3] === 'help' && parts.length === 4 && req.method === 'POST') {
      const body = await readBody(req);
      const from = String(body.from || '').trim().slice(0, 12) || '有人';
      const cur = helpOf(k);
      // 已经有一条在等：自己重复点就复用，别让别人的求助被顶掉
      if (cur && cur.status === 'wait' && cur.from !== from) {
        return send(res, 409, { ok: false, error: 'help_busy', help: cur });
      }
      k.help = {
        from,
        game: String(body.game || '').trim().slice(0, 12),
        level: Math.max(0, Math.min(9999, Math.floor(Number(body.level) || 0))),
        at: nowMs(),
        status: 'wait',
        by: '',
        answeredAt: 0
      };
      save();
      return send(res, 200, { ok: true, help: k.help });
    }

    // POST /api/kitchen/:code/help/answer  {by, accept}  —— 搭子点头 / 摇头
    if (parts[3] === 'help' && parts[4] === 'answer' && req.method === 'POST') {
      const body = await readBody(req);
      const cur = helpOf(k);
      if (!cur || cur.status !== 'wait') {
        return send(res, 404, { ok: false, error: 'no_help' });
      }
      const by = String(body.by || '').trim().slice(0, 12) || '搭子';
      if (by === cur.from) {
        return send(res, 400, { ok: false, error: 'help_self' });
      }
      cur.status = body.accept ? 'ok' : 'no';
      cur.by = by;
      cur.answeredAt = nowMs();
      save();
      return send(res, 200, { ok: true, help: cur });
    }

    // POST /api/kitchen/:code/help/clear  —— 发起方用掉这次机会（或放弃）后清场
    if (parts[3] === 'help' && parts[4] === 'clear' && req.method === 'POST') {
      k.help = null;
      save();
      return send(res, 200, { ok: true });
    }

    // POST /api/kitchen/:code/arcade  {game, name, score, level}
    // 小游戏成绩上报：每款游戏独立成榜，每一局算一条记录（带玩家名+分数+关数），各榜取前五
    if (parts[3] === 'arcade' && parts.length === 4 && req.method === 'POST') {
      const body = await readBody(req);
      const game = String(body.game || '').replace(/[^a-z0-9_]/gi, '').slice(0, 12);
      if (!game) return send(res, 400, { ok: false, error: 'bad_game' });
      const name = String(body.name || '').trim().slice(0, 12) || '无名';
      const score = Math.max(0, Math.min(999999, Math.floor(Number(body.score) || 0)));
      const level = Math.max(0, Math.min(999, Math.floor(Number(body.level) || 0)));
      if (score <= 0) return send(res, 200, { ok: true, arcade: arcadeOf(k) });

      const arcade = arcadeOf(k);
      const board = Array.isArray(arcade[game]) ? arcade[game] : [];
      // 每一局一条新记录；同一玩家可占多条榜位，各榜按分数取前五
      board.push({ name, score, level, at: nowMs() });
      board.sort((a, b) => (b.score - a.score) || (b.level - a.level));
      arcade[game] = board.slice(0, 5);
      save();
      return send(res, 200, { ok: true, arcade });
    }

    // POST /api/kitchen/:code/pantry  {pantry}  —— 厨师更新今天的食材
    if (parts[3] === 'pantry' && parts.length === 4 && req.method === 'POST') {
      const body = await readBody(req);
      const p = body.pantry;
      if (!p || !Array.isArray(p.items)) return send(res, 400, { ok: false, error: 'bad_pantry' });
      k.pantry = normalizePantry(p, pantryOf(k).ping);
      bump(k, 'pantry_changed');
      return send(res, 200, { ok: true, rev: k.rev });
    }

    // POST /api/kitchen/:code/sync  {kitchen, dishes, pantry}
    // 开发模式下的「同步」：本机为准，整包覆盖菜单与食材，一次推进一个 rev
    if (parts[3] === 'sync' && parts.length === 4 && req.method === 'POST') {
      const body = await readBody(req);
      if (Array.isArray(body.dishes)) {
        k.dishes = body.dishes
          .slice(0, 200)
          .filter((d) => d && d.id && d.name)
          .map((d) => ({
            id: String(d.id),
            name: String(d.name).slice(0, 20),
            price: Math.max(0, Number(d.price) || 0),
            category: String(d.category || '其他').slice(0, 8),
            desc: String(d.desc || '').slice(0, 120),
            minutes: Math.max(1, Math.min(600, Number(d.minutes) || 15)),
            art: Number(d.art) || 0,
            photo: typeof d.photo === 'string' && d.photo.startsWith('http') ? d.photo : null,
            available: d.available !== false
          }));
      }
      if (body.pantry && Array.isArray(body.pantry.items)) {
        k.pantry = normalizePantry(body.pantry, pantryOf(k).ping);
      }
      if (body.kitchen) {
        if (typeof body.kitchen.isOpen === 'boolean') k.isOpen = body.kitchen.isOpen;
        if (typeof body.kitchen.chefName === 'string' && body.kitchen.chefName.trim()) {
          k.chefName = body.kitchen.chefName.trim().slice(0, 12);
        }
      }
      bump(k, 'menu_changed');
      return send(res, 200, { ok: true, rev: k.rev, dishes: k.dishes.length });
    }

    // POST /api/kitchen/:code/pantry/ping  {by, note}  —— 吃货提醒更新食材
    if (parts[3] === 'pantry' && parts[4] === 'ping' && req.method === 'POST') {
      const body = await readBody(req);
      const p = pantryOf(k);
      p.ping = {
        at: nowMs(),
        by: String(body.by || '吃货').slice(0, 12),
        note: String(body.note || '').slice(0, 30)
      };
      bump(k, 'pantry_ping');
      return send(res, 200, { ok: true, rev: k.rev });
    }

    // POST /api/kitchen/:code/open  {isOpen, chefName}
    if (parts[3] === 'open' && req.method === 'POST') {
      const body = await readBody(req);
      if (typeof body.isOpen === 'boolean') k.isOpen = body.isOpen;
      if (typeof body.chefName === 'string' && body.chefName.trim()) k.chefName = body.chefName.trim().slice(0, 12);
      bump(k, 'kitchen_changed');
      return send(res, 200, { ok: true, rev: k.rev });
    }

    // GET /api/kitchen/:code/export —— 房主把自己这间房整包导出
    // 指纹已在上面校验过。包里是菜品、订单、食材、聊天密文与聊天密钥包裹，
    // 聊天正文仍是密文 —— 导出文件泄了也读不出内容，除非口令也泄了。
    if (parts[3] === 'export' && parts.length === 4 && req.method === 'GET') {
      return send(res, 200, { ok: true, version: 1, exportedAt: nowMs(), code, kitchen: k });
    }

    // POST /api/kitchen/:code/restore —— 用导出包整间覆盖回来
    if (parts[3] === 'restore' && parts.length === 4 && req.method === 'POST') {
      const body = await readBody(req);
      const pack = body.kitchen || (body.dishes || body.chat ? body : null);
      if (!pack || typeof pack !== 'object') {
        return send(res, 400, { ok: false, error: 'bad_payload', message: '这个包看起来不是厨房备份' });
      }
      if (pack.code && String(pack.code).toUpperCase() !== code) {
        return send(res, 400, { ok: false, error: 'code_mismatch', message: '备份属于另一间厨房' });
      }
      flush();
      const before = snapshot('before-restore-' + code);
      const next = Object.assign({}, pack, { code });
      if (!Array.isArray(next.dishes)) next.dishes = [];
      if (!Array.isArray(next.orders)) next.orders = [];
      if (!Array.isArray(next.events)) next.events = [];
      if (!next.chat || typeof next.chat !== 'object' || !Array.isArray(next.chat.items)) {
        next.chat = { seq: 0, items: [] };
      }
      // 口令一律保留当前的：恢复旧备份不该把口令退回去，否则房主当场被锁在门外。
      next.pass = k.pass;
      next.rev = (Number(k.rev) || 0) + 1;
      if (typeof next.chefName !== 'string' || !next.chefName) next.chefName = k.chefName;
      db.kitchens[code] = next;
      bump(next, 'kitchen_changed');
      flush();
      return send(res, 200, {
        ok: true, code, snapshot: before,
        dishes: next.dishes.length, orders: next.orders.length, chat: next.chat.items.length
      });
    }

    // POST /api/kitchen/:code/purge  —— 房主自己关掉这间厨房（要口令指纹，和其他写接口同一道门）
    // 之前没有任何「删房」入口，厨房只增不减；这也让测试房能自己收干净。
    if (parts[3] === 'purge' && parts.length === 4 && req.method === 'POST') {
      const r = purgeKitchenData(code);
      flush();
      return send(res, 200, { ok: true, code, removedPhotos: (r && r.removedPhotos) || 0, remained: Object.keys(db.kitchens).length });
    }
  }

  send(res, 404, { ok: false, error: 'not_found' });
});

function landing() {
  return `<!DOCTYPE html><html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>sfp餐馆 · 云端厨房</title>
<style>
*{box-sizing:border-box}body{margin:0;min-height:100vh;display:grid;place-items:center;
font-family:-apple-system,"PingFang SC","Noto Sans SC",sans-serif;
background:linear-gradient(160deg,#FFF8F1,#FFE9D6);color:#2B1D16}
.card{background:#fff;border-radius:26px;padding:38px 40px;max-width:440px;
box-shadow:0 18px 50px rgba(43,29,22,.10);text-align:center}
.dot{width:10px;height:10px;border-radius:50%;background:#3F8F5B;display:inline-block;margin-right:8px}
h1{font-size:26px;margin:0 0 8px}p{color:#6B5548;font-size:14px;line-height:1.7;margin:6px 0}
code{background:#FDF0E5;padding:2px 7px;border-radius:6px;font-size:13px;color:#C13F1B}
.tag{display:inline-block;background:#E9F3EC;color:#3F8F5B;border-radius:100px;
padding:5px 12px;font-size:12px;font-weight:600;margin-bottom:18px}
</style></head><body><div class="card">
<div class="tag"><span class="dot"></span>服务运行中</div>
<h1>sfp餐馆 · 云端厨房</h1>
<p>这是两台手机之间的点单通道。</p>
<p>厨房数据、菜单、订单都通过这里同步。</p>
<p style="margin-top:16px;font-size:12px;color:#A28C7D">接口 <code>/api/health</code></p>
</div></body></html>`;
}

server.listen(PORT, HOST, () => {
  console.log(`chef-foodie server listening on ${HOST}:${PORT}, data=${DATA_FILE}`);
});
