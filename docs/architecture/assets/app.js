"use strict";
/* Khung dùng chung: sidebar, phân trang, render Mermaid, zoom/pan, node tham chiếu, ảnh màn hình. */
const PAGES = [
  { group: "Tổng quan", items: [["overview.html", "Toàn cảnh hệ thống", "core"]] },
  { group: "Hệ thống", items: [
    ["clients.html", "Android & Web Admin", "android"],
    ["backend.html", "Core API", "core"],
    ["flows.html", "Luồng xử lý", "core"],
    ["data.html", "Dữ liệu & bảo vệ", "data"],
    ["deploy.html", "Triển khai", "ext"]] },
  { group: "Tính năng", items: [
    ["features/auth.html", "Xác thực & phiên", "android"],
    ["features/setup.html", "Thiết lập lần đầu", "android"],
    ["features/wallet.html", "Ví", "android"],
    ["features/category.html", "Danh mục", "android"],
    ["features/transaction.html", "Giao dịch", "android"],
    ["features/budget.html", "Ngân sách", "android"],
    ["features/home.html", "Trang chủ", "android"],
    ["features/analytics.html", "Báo cáo & Story", "android"],
    ["features/notification.html", "Thông báo", "android"],
    ["features/ai.html", "Trợ lý AI", "ai"],
    ["features/admin.html", "Web Admin", "admin"]] }
];

const body = document.body;
const ROOT = body.dataset.root || "";          // đường dẫn tới docs/architecture/
const REPO = ROOT + "../../";                    // đường dẫn tới gốc repository
const CURRENT = body.dataset.page;
const FLAT = PAGES.flatMap(g => g.items);
// Viết tắt đường dẫn trong REFS: A: Android, B: backend, W: web-admin, P: ai-service, M: migration.
const PREFIX = {
  "A:": ["android/app/src/main/java/com/example/fintrack/app/", ".java"],
  "B:": ["backend/src/main/java/com/fintrack/api/", ".java"],
  "W:": ["web-admin/src/", ""],
  "P:": ["ai-service/app/", ".py"],
  "M:": ["backend/src/main/resources/db/migration/", ".sql"]
};
const expand = p => { const k = PREFIX[p.slice(0, 2)]; return k ? k[0] + p.slice(2) + k[1] : p; };

function el(tag, attrs = {}, ...children) {
  const node = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs)) {
    if (k === "class") node.className = v; else if (k === "text") node.textContent = v; else node.setAttribute(k, v);
  }
  node.append(...children);
  return node;
}

/* Sidebar + phân trang */
const sidebar = document.getElementById("sidebar");
if (sidebar) {
  sidebar.replaceChildren(...PAGES.map(group => el("div", { class: "nav-group" },
    el("h2", { text: group.group }),
    ...group.items.map(([href, label, lane]) => {
      const a = el("a", { href: ROOT + href }, el("i", { class: "l-" + lane, "aria-hidden": "true" }), label);
      if (href === CURRENT) a.setAttribute("aria-current", "page");
      return a;
    }))));
}
const pager = document.getElementById("pager");
if (pager) {
  const i = FLAT.findIndex(p => p[0] === CURRENT);
  const link = (p, cls, hint) => el("a", { class: cls, href: ROOT + p[0] }, el("small", { text: hint }), el("strong", { text: p[1] }));
  if (i > 0) pager.append(link(FLAT[i - 1], "prev", "Trang trước"));
  if (i >= 0 && i < FLAT.length - 1) pager.append(link(FLAT[i + 1], "next", "Trang sau"));
}

/* Nút in và thông báo ngắn */
const toast = el("div", { class: "toast", role: "status", "aria-live": "polite" });
body.append(toast);
let toastTimer;
function say(text) { toast.textContent = text; clearTimeout(toastTimer); toastTimer = setTimeout(() => (toast.textContent = ""), 4000); }
document.getElementById("print")?.addEventListener("click", () => window.print());

/* Ảnh màn hình: hiện ảnh nếu file đã có, nếu chưa thì chỉ ra tên file cần thả vào. */
document.querySelectorAll(".shot[data-src]").forEach(shot => {
  const frame = shot.querySelector(".frame");
  const src = shot.dataset.src;
  // Không dùng loading="lazy": ảnh chưa gắn vào trang thì trình duyệt không bao giờ tải.
  const img = el("img", { alt: shot.querySelector("figcaption")?.textContent || "" });
  img.addEventListener("load", () => frame.replaceChildren(img));
  frame.replaceChildren(el("p", { class: "missing" }, "Chưa có ảnh. Thả file vào", el("code", { text: "docs/architecture/" + src })));
  img.src = ROOT + src;
});

/* Mermaid: làn màu chuẩn được thêm vào mọi flowchart để các trang dùng chung một quy ước. */
const LANES = `
classDef android fill:#DDEFE3,stroke:#2E6B4C,color:#173B2F
classDef admin fill:#E1E9F6,stroke:#3E5F96,color:#1E2F4D
classDef core fill:#1F6B4A,stroke:#174E37,color:#FFFFFF
classDef data fill:#E6E9EE,stroke:#5B6676,color:#1F2833
classDef ai fill:#F6E7BF,stroke:#9A7A22,color:#3D3110
classDef ext fill:#F3EBDD,stroke:#A88B5C,color:#3E3220
classDef rule fill:#FFFFFF,stroke:#9DB3A5,color:#173B2F,stroke-dasharray:4 3
classDef bad fill:#FBE9E4,stroke:#B4553C,color:#5A2416`;

function enhanceFigure(fig) {
  const stage = fig.querySelector(".stage");
  const canvas = fig.querySelector(".canvas");
  const svg = canvas.querySelector("svg");
  if (!svg) return;
  svg.setAttribute("role", "img");
  svg.setAttribute("aria-label", fig.querySelector("h3")?.textContent || "Sơ đồ");

  // Zoom/pan: nút +/−, Ctrl + cuộn chuột, kéo để di chuyển.
  let s = 1, x = 0, y = 0;
  const apply = () => { canvas.style.transform = `translate(${x}px,${y}px) scale(${s})`; };
  const zoom = (factor) => { s = Math.min(4, Math.max(0.4, s * factor)); apply(); };
  const tools = el("div", { class: "tools" });
  const tool = (label, text, fn) => { const b = el("button", { type: "button", "aria-label": label, title: label, text }); b.addEventListener("click", fn); tools.append(b); };
  tool("Phóng to", "+", () => zoom(1.25));
  tool("Thu nhỏ", "−", () => zoom(0.8));
  tool("Về kích thước gốc", "↺", () => { s = 1; x = 0; y = 0; apply(); });
  tool("Xem toàn màn hình", "⛶", async () => {
    try { if (document.fullscreenElement) await document.exitFullscreen(); else await fig.requestFullscreen(); }
    catch { say("Trình duyệt không cho bật toàn màn hình."); }
  });
  fig.querySelector(".fig-bar").append(tools);
  stage.addEventListener("wheel", e => {
    if (!e.ctrlKey) return;
    e.preventDefault();
    zoom(e.deltaY < 0 ? 1.1 : 0.9);
  }, { passive: false });
  let drag = null;
  stage.addEventListener("pointerdown", e => {
    if (e.button !== 0 || e.target.closest(".has-ref")) return;
    drag = { px: e.clientX, py: e.clientY, x, y }; stage.setPointerCapture(e.pointerId); stage.classList.add("dragging");
  });
  stage.addEventListener("pointermove", e => {
    if (!drag) return;
    x = drag.x + e.clientX - drag.px;
    y = drag.y + e.clientY - drag.py;
    apply();
  });
  const end = () => { drag = null; stage.classList.remove("dragging"); };
  stage.addEventListener("pointerup", end);
  stage.addEventListener("pointercancel", end);

  // Node có tham chiếu source: bấm để xem file và ghi chú.
  // Chỉ sơ đồ có data-refs mới gắn source, tránh trùng id node giữa các sơ đồ trong một trang.
  const refs = "refs" in fig.dataset ? window.REFS || {} : {};
  const panel = el("div", { class: "ref-panel", hidden: "" });
  const caption = fig.querySelector("figcaption");
  if (caption) caption.before(panel); else fig.append(panel);
  const links = "links" in fig.dataset ? window.LINKS || {} : {};
  svg.querySelectorAll("g.node").forEach(node => {
    const id = node.dataset.id || (node.id.match(/flowchart-(.+)-\d+$/) || [])[1];
    if (links[id]) {
      // Node điều hướng: bấm để mở trang tính năng tương ứng.
      node.classList.add("has-ref");
      node.setAttribute("tabindex", "0");
      node.setAttribute("role", "link");
      node.setAttribute("aria-label", node.textContent.trim().replace(/\s+/g, " ") + ": mở trang");
      const go = () => { location.href = ROOT + links[id]; };
      node.addEventListener("click", go);
      node.addEventListener("keydown", e => { if (e.key === "Enter") go(); });
      return;
    }
    const ref = refs[id];
    if (!ref) return;
    const label = node.textContent.trim().replace(/\s+/g, " ");
    node.classList.add("has-ref");
    node.setAttribute("tabindex", "0");
    node.setAttribute("role", "button");
    node.setAttribute("aria-label", label + ": xem source");
    const open = () => {
      const close = el("button", { type: "button", "aria-label": "Đóng", text: "×" });
      close.addEventListener("click", () => { panel.hidden = true; node.focus(); });
      const parts = [el("strong", { text: label }), el("span"), close];
      const paths = Array.isArray(ref[0]) ? ref[0] : [ref[0]];
      paths.map(expand).forEach(p => parts.push(el("a", { class: "path", href: REPO + p, target: "_blank", rel: "noopener", text: p })));
      if (ref[1]) parts.push(el("p", { text: ref[1] }));
      panel.replaceChildren(...parts);
      panel.hidden = false;
    };
    node.addEventListener("click", open);
    node.addEventListener("keydown", e => { if (e.key === "Enter" || e.key === " ") { e.preventDefault(); open(); } });
  });
}

async function renderDiagrams() {
  const blocks = [...document.querySelectorAll("pre.mermaid")];
  if (!blocks.length) return;
  if (!window.mermaid) { blocks.forEach(b => b.replaceWith(el("p", { class: "diagram-error", text: "Không tải được assets/vendor/mermaid.min.js." }))); return; }
  // innerHTML (không phải textContent) để giữ <br> trong nhãn; Mermaid tự giải mã entity.
  blocks.forEach(b => { if (/^\s*(flowchart|graph)\b/.test(b.textContent)) b.innerHTML = b.innerHTML.trimEnd() + "\n" + LANES; });
  mermaid.initialize({
    startOnLoad: false, theme: "base", securityLevel: "strict",
    fontFamily: '"Be Vietnam Pro","Segoe UI",Arial,sans-serif',
    themeVariables: {
      fontSize: "14px", primaryColor: "#EEF4EF", primaryBorderColor: "#7FA08B", primaryTextColor: "#173B2F",
      lineColor: "#7D9886", textColor: "#22302A", secondaryColor: "#F6E7BF", tertiaryColor: "#F4F7F3",
      clusterBkg: "#F7FAF6", clusterBorder: "#C9D8CD", edgeLabelBackground: "#FFFFFF",
      actorBkg: "#EEF4EF", actorBorder: "#7FA08B", actorTextColor: "#173B2F", signalColor: "#4E6B5A", signalTextColor: "#22302A",
      noteBkgColor: "#FBF5E6", noteBorderColor: "#E0CF9C", noteTextColor: "#4E4120",
      labelBoxBkgColor: "#EEF4EF", labelBoxBorderColor: "#7FA08B", activationBkgColor: "#DDEFE3", activationBorderColor: "#2E6B4C",
      sequenceNumberColor: "#FFFFFF"
    },
    flowchart: { curve: "basis", padding: 12, nodeSpacing: 34, rankSpacing: 46 },
    sequence: { showSequenceNumbers: true, mirrorActors: false, actorMargin: 60, messageFontSize: 13, noteFontSize: 12, wrap: true, width: 190, messageMargin: 30 },
    er: { fontSize: 13 }, state: { padding: 10 }
  });
  await document.fonts?.ready;
  // mermaid.run vẽ lần lượt mọi khối, gom lỗi và ném lỗi đầu tiên sau cùng;
  // khối lỗi hoặc không có <svg>, hoặc có svg lỗi (aria-roledescription="error").
  try { await mermaid.run({ nodes: blocks }); }
  catch (err) { console.error(err); }
  blocks.filter(b => !b.querySelector("svg:not([aria-roledescription='error'])")).forEach(b => b.replaceWith(el("p", { class: "diagram-error", text: "Lỗi sơ đồ, xem console để biết chi tiết." })));
  document.querySelectorAll("figure.fig").forEach(enhanceFigure);
  body.dataset.diagrams = "ready";
}
// Script thường (không phải module) để trang mở được qua file:// khi offline, nên không dùng top-level await.
document.addEventListener("DOMContentLoaded", () => { renderDiagrams().catch(err => console.error(err)); });
