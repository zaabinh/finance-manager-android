"use strict";

/* ---------- Tab: giữ trạng thái trên URL (#giao-dien / #kien-truc) để link trong CV trỏ thẳng được ---------- */
const TABS = { ui: "giao-dien", arch: "kien-truc" };
const tabButtons = [...document.querySelectorAll('[role="tab"]')];

/* ---------- Chuyển nhanh: mỗi mục [data-jump] của tab đang mở có một nút trên thanh bên phải ---------- */
const jump = document.createElement("nav");
jump.className = "jump";
jump.setAttribute("aria-label", "Chuyển nhanh tới mục");
document.body.append(jump);
const reduceMotion = matchMedia("(prefers-reduced-motion: reduce)");
let jumpObserver = null;
// Icon nét 24x24, vẽ bằng stroke currentColor.
const JUMP_ICONS = {
  home: '<path d="M3 11l9-7 9 7"/><path d="M5 10v10h14V10"/><path d="M10 20v-6h4v6"/>',
  mic: '<rect x="9" y="3" width="6" height="11" rx="3"/><path d="M5 11a7 7 0 0 0 14 0"/><path d="M12 18v3"/>',
  chart: '<path d="M4 20V4"/><path d="M4 20h16"/><path d="M8 16v-5"/><path d="M12 16V8"/><path d="M16 16v-3"/>',
  grid: '<rect x="4" y="4" width="6" height="6" rx="1"/><rect x="14" y="4" width="6" height="6" rx="1"/><rect x="4" y="14" width="6" height="6" rx="1"/><rect x="14" y="14" width="6" height="6" rx="1"/>',
  flow: '<rect x="3" y="4" width="6" height="5" rx="1"/><rect x="15" y="4" width="6" height="5" rx="1"/><rect x="9" y="15" width="6" height="5" rx="1"/><path d="M6 9v2a2 2 0 0 0 2 2h8a2 2 0 0 0 2-2V9"/><path d="M12 13v2"/>',
  server: '<rect x="3" y="4" width="18" height="7" rx="2"/><rect x="3" y="13" width="18" height="7" rx="2"/><path d="M7 7.5h.01"/><path d="M7 16.5h.01"/>',
  plug: '<path d="M9 3v5"/><path d="M15 3v5"/><path d="M6 8h12v3a6 6 0 0 1-12 0z"/><path d="M12 17v4"/>',
  code: '<path d="M8 7l-5 5 5 5"/><path d="M16 7l5 5-5 5"/><path d="M13.5 5l-3 14"/>',
  layers: '<path d="M12 3l9 5-9 5-9-5z"/><path d="M3 13l9 5 9-5"/>'
};

function buildJump() {
  const panel = document.querySelector('[role="tabpanel"]:not([hidden])');
  const targets = panel ? [...panel.querySelectorAll("[data-jump]")] : [];
  const buttons = targets.map(target => {
    const btn = document.createElement("button");
    btn.type = "button";
    btn.innerHTML = `<svg viewBox="0 0 24 24" aria-hidden="true">${JUMP_ICONS[target.dataset.jumpIcon] || ""}</svg>`;
    const label = document.createElement("span");
    label.textContent = target.dataset.jump;
    btn.append(label);
    btn.addEventListener("click", () => target.scrollIntoView({ behavior: reduceMotion.matches ? "auto" : "smooth", block: "start" }));
    return btn;
  });
  jump.replaceChildren(...buttons);
  jumpObserver?.disconnect();
  // Mục đang cắt ngang giữa màn hình là mục hiện tại.
  jumpObserver = new IntersectionObserver(entries => entries.forEach(entry => {
    if (!entry.isIntersecting) return;
    const i = targets.indexOf(entry.target);
    buttons.forEach((b, j) => { if (j === i) b.setAttribute("aria-current", "location"); else b.removeAttribute("aria-current"); });
  }), { rootMargin: "-45% 0px -50% 0px" });
  targets.forEach(t => jumpObserver.observe(t));
}

// Ẩn thanh khi hero còn chiếm phần trên màn hình, để không che ảnh điện thoại.
new IntersectionObserver(([entry]) => jump.classList.toggle("away", entry.isIntersecting), { rootMargin: "0px 0px -40% 0px" })
  .observe(document.querySelector(".hero"));

function selectTab(key, { focus = false, scroll = false, keepHash = false } = {}) {
  tabButtons.forEach(btn => {
    const on = btn.dataset.tab === key;
    btn.setAttribute("aria-selected", String(on));
    btn.tabIndex = on ? 0 : -1;
    document.getElementById(TABS[btn.dataset.tab]).hidden = !on;
    if (on && focus) btn.focus();
  });
  if (!keepHash && location.hash.slice(1) !== TABS[key]) history.replaceState(null, "", "#" + TABS[key]);
  if (scroll) document.querySelector(".tabbar").scrollIntoView({ behavior: "smooth" });
  buildJump();
}

buildJump();

tabButtons.forEach((btn, i) => {
  btn.addEventListener("click", () => selectTab(btn.dataset.tab));
  btn.addEventListener("keydown", e => {
    if (e.key !== "ArrowRight" && e.key !== "ArrowLeft") return;
    e.preventDefault();
    const next = tabButtons[(i + (e.key === "ArrowRight" ? 1 : tabButtons.length - 1)) % tabButtons.length];
    selectTab(next.dataset.tab, { focus: true });
  });
});
document.querySelectorAll("[data-tab-link]").forEach(a => a.addEventListener("click", e => {
  e.preventDefault();
  selectTab(a.dataset.tabLink, { scroll: true });
}));
const hashTarget = location.hash.length > 1 && document.getElementById(decodeURIComponent(location.hash.slice(1)));
const hashPanel = hashTarget && hashTarget.closest('[role="tabpanel"]');
if (hashPanel) {
  selectTab(Object.keys(TABS).find(k => TABS[k] === hashPanel.id), { keepHash: hashTarget !== hashPanel });
  if (hashTarget !== hashPanel) hashTarget.scrollIntoView();
}

/* ---------- Sơ đồ kiến trúc: toàn cảnh + từng luồng chạy trên cùng một bản đồ ---------- */
const NODES = {
  android: ["Ứng dụng Android", "Java và XML Views, tổ chức theo tính năng, hướng MVVM.", ["Retrofit/OkHttp gọi Core API, token làm mới tự động khi hết hạn.", "Không giữ khóa của Gemini hay Firebase server.", "Nhận push FCM rồi tự đọc nội dung qua API."]],
  admin: ["Web Admin", "React 19, TypeScript, Vite, TanStack Query.", ["Thống kê, người dùng, danh mục mặc định, thông báo hệ thống.", "Bản build do Nginx phục vụ, /api proxy về Core."]],
  fcm: ["Firebase Cloud Messaging", "Dịch vụ bên ngoài, gửi push tới điện thoại.", ["Push worker gọi FCM HTTP v1 mỗi 5 giây từ outbox.", "Payload data-only, chỉ mang mã định danh.", "Token UNREGISTERED thì thiết bị bị tắt."]],
  cf: ["Cloudflare", "Dịch vụ bên ngoài, cửa vào công khai.", ["DNS cho tên miền API và trang quản trị.", "Proxy bật, SSL Full (strict) với Origin CA.", "CI kiểm sẵn sàng qua Cloudflare sau mỗi lần deploy."]],
  proxy: ["Nginx và Caddy", "Reverse proxy trên VPS.", ["Chỉ Nginx của host mở cổng 80/443.", "Caddy chuyển đường API vào Core; Web Admin có Nginx riêng."]],
  core: ["Core API (Spring Boot)", "Điểm kiểm soát duy nhất cho dữ liệu tài chính.", ["71 endpoint REST, JWT, quyền USER/ADMIN và quyền sở hữu.", "AI Gateway: quota, dựng ngữ cảnh, biến gợi ý thành bản nháp.", "Worker thông báo: producer, email, push."]],
  pg: ["PostgreSQL 17", "Nguồn sự thật của mọi con số.", ["Schema do Flyway quản lý, V1 đến V18.", "Giao dịch và bút toán ghi nguyên tử, trigger kiểm lúc commit.", "Hộp thư, outbox, phiên đăng nhập cũng nằm ở đây."]],
  redis: ["Redis 7.4", "Bộ đếm, không chứa tiền.", ["Giới hạn tần suất đăng nhập và quota AI bằng script Lua.", "Redis lỗi thì dùng tạm bộ đếm trong bộ nhớ."]],
  ai: ["AI service (FastAPI)", "Dịch vụ nội bộ, không có đường public.", ["Ba endpoint: giọng nói, hóa đơn, chat.", "Core gọi bằng X-Internal-Token trong mạng Docker.", "Không truy cập database tài chính."]],
  gemini: ["Gemini API", "Dịch vụ bên ngoài, model gemini-flash-lite-latest.", ["Gọi qua endpoint tương thích OpenAI.", "JSON đầu ra được kiểm schema, sai thì thử lại một lần.", "Lỗi 503/429 thử lại nhanh, không thử lại khi timeout."]],
  resend: ["Resend", "Dịch vụ bên ngoài, gửi email.", ["Mã OTP 4 số khi đăng ký, gửi sau khi commit.", "Email thông báo qua outbox, worker mỗi 10 giây."]],
  gha: ["GitHub Actions", "CI/CD.", ["Mỗi pull request chạy CI cho backend, Android, Web Admin, AI service và kiểm tra deploy.", "Push lên develop thì build image và tự deploy lên VPS."]],
  ghcr: ["GitHub Container Registry", "Kho image Docker.", ["Mỗi image gắn tag bằng SHA của commit.", "deploy.sh từ chối image có nhãn khác SHA yêu cầu."]]
};

const FLOWS = {
  transaction: { title: "Ghi một giao dịch", hint: "Từ lúc bấm Lưu tới khi số dư đổi, kể cả khi mạng gửi lại hai lần.", steps: [
    { n: ["android"], e: ["e-and-cf"], t: "Android gửi giao dịch", d: "POST /api/v1/transactions kèm JWT và một clientRequestId mới cho mỗi lần thêm." },
    { n: ["cf", "proxy"], e: ["e-cf-proxy", "e-proxy-core"], t: "Qua Cloudflare vào VPS", d: "Cloudflare nhận HTTPS, Nginx và Caddy chuyển request tới Core API." },
    { n: ["core"], e: [], t: "Kiểm quyền và chống trùng", d: "Core kiểm JWT, ví và danh mục có thuộc người dùng không. clientRequestId cùng fingerprint nhận ra request gửi lại." },
    { n: ["pg"], e: ["e-core-pg"], t: "Ghi sổ trong một transaction", d: "Khóa các ví liên quan theo thứ tự cố định, ghi giao dịch và bút toán; trigger kiểm bộ bút toán lúc commit, số dư không âm." },
    { n: ["android"], e: ["e-and-cf"], t: "Trả kết quả", d: "Giao dịch mới trả 201, gửi lại hợp lệ trả 200 với giao dịch cũ. Trang chủ và báo cáo đọc lại từ sổ." }
  ] },
  ai: { title: "Nhập bằng AI", hint: "Giọng nói, ảnh hóa đơn hay tin nhắn đều đi chung một đường và kết thúc ở bản nháp.", steps: [
    { n: ["android"], e: ["e-and-cf"], t: "Người dùng nói, chụp hoặc nhắn", d: "App gửi tới endpoint AI của Core. App không giữ khóa Gemini." },
    { n: ["cf", "proxy", "core"], e: ["e-cf-proxy", "e-proxy-core"], t: "AI Gateway nhận request", d: "Core xác thực, kiểm đầu vào và dựng ngữ cảnh từ ví, danh mục của chính người dùng." },
    { n: ["redis"], e: ["e-core-redis"], t: "Kiểm quota", d: "Bộ đếm theo cửa sổ cố định trên Redis; hết quota thì dừng trước khi tốn lượt gọi Gemini." },
    { n: ["ai"], e: ["e-core-ai"], t: "Chuyển sang AI service", d: "Core gọi FastAPI trong mạng Docker bằng X-Internal-Token." },
    { n: ["gemini"], e: ["e-ai-gemini"], t: "Gemini đọc nội dung", d: "gemini-flash-lite-latest trả JSON; AI service kiểm schema và thử lại một lần nếu sai." },
    { n: ["core"], e: ["e-core-ai"], t: "Biến gợi ý thành bản nháp", d: "DraftResolver đổi tên ví, danh mục thành id; DraftValidator đánh dấu trường thiếu hoặc chưa chắc." },
    { n: ["android"], e: ["e-and-cf"], t: "Người dùng lưu", d: "Form giao dịch mở với dữ liệu điền sẵn. Chỉ khi người dùng bấm Lưu mới đi tiếp luồng Ghi giao dịch." }
  ] },
  notify: { title: "Cảnh báo ngân sách", hint: "Thông báo không gửi trong request ghi giao dịch, mà qua sự kiện và outbox nên không mất khi provider lỗi.", steps: [
    { n: ["pg"], e: ["e-core-pg"], t: "Sự kiện tài chính", d: "Trigger ghi notification_finance_events khi giao dịch, ngân sách hoặc cài đặt thay đổi." },
    { n: ["core", "pg"], e: ["e-core-pg"], t: "Producer quyết định", d: "Mỗi 60 giây đánh giá ngưỡng và mức đã báo trong chu kỳ; ghi hộp thư và outbox trong cùng một transaction." },
    { n: ["fcm"], e: ["e-core-fcm"], t: "Push qua Firebase", d: "Push worker mỗi 5 giây gọi FCM HTTP v1, lỗi tạm thời thử lại có giãn cách." },
    { n: ["resend"], e: ["e-core-resend"], t: "Email qua Resend", d: "Nếu người dùng bật email, email worker mỗi 10 giây gửi qua Resend." },
    { n: ["android"], e: ["e-fcm-and", "e-and-cf"], t: "Android hiện thông báo", d: "App kiểm đúng tài khoản và phiên, đọc nội dung qua API có xác thực rồi đưa lên khay thông báo." }
  ] },
  deploy: { title: "Triển khai bản mới", hint: "Từ một commit trên develop tới bản chạy trên Vultr, có đường lui sẵn.", steps: [
    { n: ["gha"], e: [], t: "CI trên pull request", d: "Backend, Android (4 biến thể), Web Admin, AI service và script deploy đều được kiểm trước khi merge." },
    { n: ["ghcr"], e: ["e-gha-ghcr"], t: "Build và đẩy image", d: "Push lên develop thì build image, gắn tag bằng SHA của commit, đẩy lên GHCR." },
    { n: ["core", "ai", "proxy"], e: ["e-ghcr-vps"], z: true, t: "deploy.sh trên VPS Vultr", d: "GitHub Actions SSH vào VPS. deploy.sh kéo image, kiểm nhãn khớp SHA rồi docker compose up." },
    { n: ["core"], e: [], z: true, t: "Healthcheck hoặc quay về", d: "Chờ các service khỏe; không khỏe thì tự quay về tag cũ đã ghi lại trước khi đổi." },
    { n: ["cf"], e: ["e-cf-proxy", "e-proxy-core"], t: "Kiểm từ bên ngoài", d: "CI gọi API qua Cloudflare để chắc bản mới thật sự phục vụ được người dùng." }
  ] }
};

const map = document.getElementById("map");
const detail = document.getElementById("detail");
const stepsEl = document.getElementById("steps");
const stepNav = document.getElementById("step-nav");
const prevBtn = document.getElementById("prev");
const nextBtn = document.getElementById("next");
const nodeEls = Object.fromEntries([...map.querySelectorAll(".n")].map(g => [g.dataset.id, g]));
const zone = map.querySelector(".zone");
let mode = "overview";
let step = 0;
let selected = "core";

function el(tag, text) {
  const x = document.createElement(tag);
  if (text != null) x.textContent = text;
  return x;
}

function showNode(id) {
  selected = id;
  Object.values(nodeEls).forEach(g => g.classList.toggle("sel", g.dataset.id === id));
  const [title, desc, items] = NODES[id];
  const ul = el("ul");
  items.forEach(t => ul.append(el("li", t)));
  detail.replaceChildren(el("b", title), el("p", desc), ul);
}

function clearFlow() {
  map.classList.remove("flowing");
  map.querySelectorAll(".in,.cur").forEach(x => x.classList.remove("in", "cur"));
}

function paintStep() {
  const flow = FLOWS[mode];
  clearFlow();
  map.classList.add("flowing");
  const mark = (ids, cls) => ids.forEach(id => {
    const node = nodeEls[id] || document.getElementById(id);
    node.classList.add(...cls);
    map.querySelectorAll(`.el[data-for="${id}"]`).forEach(l => l.classList.add(...cls));
  });
  flow.steps.forEach(s => { mark(s.n, ["in"]); mark(s.e, ["in"]); if (s.z) zone.classList.add("in"); });
  const cur = flow.steps[step];
  mark(cur.n, ["cur"]);
  mark(cur.e, ["cur"]);
  [...stepsEl.children].forEach((li, i) => {
    const b = li.firstChild;
    if (i === step) b.setAttribute("aria-current", "step"); else b.removeAttribute("aria-current");
  });
  prevBtn.disabled = step === 0;
  nextBtn.disabled = step === flow.steps.length - 1;
  detail.replaceChildren(el("b", `Bước ${step + 1}: ${cur.t}`), el("p", cur.d));
}

function setMode(next) {
  mode = next;
  document.querySelectorAll(".mode").forEach(b => b.setAttribute("aria-pressed", String(b.dataset.mode === next)));
  document.getElementById("deploy-link").hidden = next !== "deploy";
  Object.values(nodeEls).forEach(g => g.classList.remove("sel"));
  if (next === "overview") {
    clearFlow();
    document.getElementById("mode-title").textContent = "Toàn cảnh";
    document.getElementById("mode-hint").textContent = "Bấm vào một khối trên sơ đồ để xem nó làm gì.";
    stepsEl.hidden = true;
    stepNav.hidden = true;
    showNode(selected);
    return;
  }
  const flow = FLOWS[next];
  document.getElementById("mode-title").textContent = flow.title;
  document.getElementById("mode-hint").textContent = flow.hint;
  stepsEl.replaceChildren(...flow.steps.map((s, i) => {
    const li = el("li");
    const b = el("button");
    b.type = "button";
    b.append(el("span"));
    b.lastChild.append(el("b", s.t));
    b.addEventListener("click", () => { step = i; paintStep(); });
    li.append(b);
    return li;
  }));
  stepsEl.hidden = false;
  stepNav.hidden = false;
  step = 0;
  paintStep();
}

document.querySelectorAll(".mode").forEach(b => b.addEventListener("click", () => setMode(b.dataset.mode)));
prevBtn.addEventListener("click", () => { if (step > 0) { step--; paintStep(); } });
nextBtn.addEventListener("click", () => { if (step < FLOWS[mode].steps.length - 1) { step++; paintStep(); } });

function pickNode(id) {
  if (mode !== "overview") {
    const i = FLOWS[mode].steps.findIndex(s => s.n.includes(id));
    if (i >= 0) { step = i; paintStep(); return; }
    selected = id;
    setMode("overview");
    return;
  }
  showNode(id);
}
Object.values(nodeEls).forEach(g => {
  g.addEventListener("click", () => pickNode(g.dataset.id));
  g.addEventListener("keydown", e => {
    if (e.key === "Enter" || e.key === " ") { e.preventDefault(); pickNode(g.dataset.id); }
  });
});

showNode(selected);
