package com.flowread.app.remote

/**
 * The management page served to a browser on the same LAN.
 *
 * The page talks to the local HTTP server through same-origin fetches; the
 * access key is checked when the page is first loaded and remembered in an
 * HttpOnly cookie, so the JavaScript never has to handle the key itself.
 */
object RemoteAdminPage {

    fun html(): String = PAGE

    private val PAGE = """
<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>流水听读 · 远程管理</title>
<style>
  :root {
    --bg: #f4f6f5;
    --surface: #ffffff;
    --text: #1c2422;
    --muted: #697572;
    --line: #e2e8e5;
    --primary: #12665a;
    --primary-soft: #e3f2ee;
    --danger: #b3261e;
    --danger-soft: #fbeae8;
  }
  * { box-sizing: border-box; }
  body {
    margin: 0;
    background: var(--bg);
    color: var(--text);
    font: 15px/1.55 -apple-system, BlinkMacSystemFont, "Segoe UI", "PingFang SC",
      "Microsoft YaHei", sans-serif;
  }
  header {
    position: sticky;
    top: 0;
    z-index: 2;
    display: flex;
    align-items: center;
    gap: 16px;
    padding: 14px max(18px, calc((100vw - 980px) / 2));
    background: rgba(244, 246, 245, .92);
    backdrop-filter: blur(10px);
    border-bottom: 1px solid var(--line);
  }
  .brand { display: flex; align-items: center; gap: 12px; flex: 1; }
  .mark {
    width: 38px; height: 38px; border-radius: 12px;
    display: grid; place-items: center;
    background: var(--primary); color: #fff; font-weight: 700; font-size: 19px;
  }
  h1 { margin: 0; font-size: 18px; letter-spacing: .02em; }
  .sub { color: var(--muted); font-size: 12px; }
  main {
    max-width: 980px;
    margin: 0 auto;
    padding: 20px 18px 48px;
    display: grid;
    gap: 16px;
  }
  .card {
    background: var(--surface);
    border: 1px solid var(--line);
    border-radius: 18px;
    padding: 18px;
    box-shadow: 0 8px 30px rgba(18, 36, 31, .04);
  }
  .card-head {
    display: flex; align-items: center; gap: 12px;
    flex-wrap: wrap; margin-bottom: 14px;
  }
  h2 { margin: 0; font-size: 16px; }
  .grow { flex: 1; }
  .muted { color: var(--muted); font-size: 13px; }
  .pill {
    display: inline-block; padding: 1px 9px; border-radius: 999px;
    background: var(--primary-soft); color: var(--primary);
    font-size: 12px; font-weight: 600; margin-left: 4px;
  }
  button {
    appearance: none; border: 0; border-radius: 11px;
    padding: 10px 16px; font: inherit; font-weight: 600;
    background: var(--primary); color: #fff; cursor: pointer;
  }
  button:disabled { opacity: .45; cursor: default; }
  button.ghost { background: var(--primary-soft); color: var(--primary); }
  button.danger { background: var(--danger-soft); color: var(--danger); }
  .drop {
    display: flex; flex-direction: column; align-items: center; justify-content: center;
    gap: 4px; min-height: 132px; padding: 18px;
    border: 1.5px dashed #b9c8c3; border-radius: 14px;
    background: #fafcfb; color: var(--text); cursor: pointer;
    text-align: center; transition: border-color .15s, background .15s;
  }
  .drop:hover, .drop.over { border-color: var(--primary); background: var(--primary-soft); }
  .drop input { display: none; }
  .drop strong { color: var(--primary); }
  .row { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; margin-top: 12px; }
  .field {
    width: 100%; border: 1px solid var(--line); border-radius: 12px;
    padding: 11px 13px; font: inherit; color: var(--text);
    background: #fbfdfc;
    transition: border-color .15s, box-shadow .15s;
  }
  .field:focus {
    outline: none; border-color: var(--primary);
    box-shadow: 0 0 0 3px rgba(18, 102, 90, .12);
  }
  .field + .field { margin-top: 10px; }
  textarea.field { min-height: 148px; resize: vertical; line-height: 1.6; }
  .field::placeholder { color: #9aa8a4; }
  .list { display: grid; gap: 8px; }
  .item {
    display: flex; align-items: center; gap: 12px;
    padding: 11px 12px; border: 1px solid var(--line);
    border-radius: 12px; background: #fff;
  }
  .item .title { flex: 1; min-width: 0; }
  .item .title b {
    display: block; font-size: 14px; font-weight: 600;
    overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
  }
  .item .title span { font-size: 12px; color: var(--muted); }
  .item button { padding: 6px 10px; font-size: 12px; }
  input[type=checkbox] { width: 17px; height: 17px; accent-color: var(--primary); }
  .check { display: inline-flex; align-items: center; gap: 6px; color: var(--muted); font-size: 13px; }
  .empty { padding: 28px; text-align: center; color: var(--muted); }
  footer {
    max-width: 980px; margin: 0 auto; padding: 0 18px 34px;
    color: var(--muted); font-size: 12px; text-align: center;
  }
  @media (max-width: 520px) {
    header { padding: 12px 16px; }
    main { padding: 14px 12px 36px; }
    .card { padding: 14px; border-radius: 15px; }
    .item { padding: 10px; }
  }
</style>
</head>
<body>
<header>
  <div class="brand">
    <div class="mark">读</div>
    <div>
      <h1>流水听读</h1>
      <div class="sub">远程管理 · 同一局域网</div>
    </div>
  </div>
  <button id="refresh" class="ghost">刷新</button>
</header>

<main>
  <section class="card">
    <div class="card-head">
      <h2>批量导入</h2>
      <span class="grow"></span>
      <span id="fileHint" class="muted">支持 .txt，可多选</span>
    </div>
    <label class="drop" id="drop">
      <input id="files" type="file" multiple accept=".txt,text/plain">
      <strong>选择 TXT 文件</strong>
      <span class="muted">也可以把文件拖到这里</span>
    </label>
    <div class="row">
      <button id="upload" disabled>开始导入</button>
      <span id="status" class="muted"></span>
    </div>
  </section>

  <section class="card">
    <div class="card-head">
      <h2>创建文章</h2>
      <span class="grow"></span>
      <span class="muted">粘贴正文，自动分句并逐句翻译</span>
    </div>
    <input id="createTitle" class="field" type="text" maxlength="64"
      placeholder="标题（可选，默认取正文第一句）">
    <textarea id="createContent" class="field" rows="7"
      placeholder="粘贴英文文章正文，例如段落、新闻或演讲稿…"></textarea>
    <div class="row">
      <button id="create" disabled>创建文章</button>
      <span id="createStatus" class="muted"></span>
    </div>
  </section>

  <section class="card">
    <div class="card-head">
      <h2>文章库<span id="count" class="pill">0</span></h2>
      <span class="grow"></span>
      <label class="check"><input type="checkbox" id="all"> 全选</label>
      <button id="delete" class="danger" disabled>删除所选</button>
    </div>
    <div id="list" class="list"></div>
    <div id="empty" class="empty" hidden>还没有文章，先在上方导入几篇吧。</div>
  </section>
</main>

<footer>仅在开启「远程管理」时可用 · 关闭 App 中的开关后立即停止</footer>

<script>
(function () {
  "use strict";

  var state = {
    articles: [],
    selected: new Set(),
    busy: false
  };

  var listEl = document.getElementById("list");
  var emptyEl = document.getElementById("empty");
  var countEl = document.getElementById("count");
  var allEl = document.getElementById("all");
  var deleteEl = document.getElementById("delete");
  var statusEl = document.getElementById("status");
  var uploadEl = document.getElementById("upload");
  var fileInput = document.getElementById("files");
  var fileHint = document.getElementById("fileHint");
  var dropEl = document.getElementById("drop");
  var createTitleEl = document.getElementById("createTitle");
  var createContentEl = document.getElementById("createContent");
  var createEl = document.getElementById("create");
  var createStatusEl = document.getElementById("createStatus");

  function setStatus(text) {
    statusEl.textContent = text || "";
  }

  function setCreateStatus(text) {
    createStatusEl.textContent = text || "";
  }

  function updateCreateUi() {
    var hasContent = createContentEl.value.trim().length > 0;
    createEl.disabled = state.busy || !hasContent;
    createTitleEl.disabled = state.busy;
    createContentEl.disabled = state.busy;
  }

  function formatDate(ms) {
    try {
      return new Date(ms).toLocaleDateString("zh-CN");
    } catch (e) {
      return "";
    }
  }

  function updateSelectionUi() {
    deleteEl.disabled = state.busy || state.selected.size === 0;
    deleteEl.textContent = state.selected.size > 0
      ? "删除所选 (" + state.selected.size + ")"
      : "删除所选";
    allEl.checked = state.articles.length > 0 && state.selected.size === state.articles.length;
    allEl.indeterminate = state.selected.size > 0 && state.selected.size < state.articles.length;
  }

  function render() {
    listEl.textContent = "";
    countEl.textContent = String(state.articles.length);
    emptyEl.hidden = state.articles.length > 0;

    state.articles.forEach(function (article) {
      var row = document.createElement("div");
      row.className = "item";

      var box = document.createElement("input");
      box.type = "checkbox";
      box.checked = state.selected.has(article.id);
      box.addEventListener("change", function () {
        if (box.checked) {
          state.selected.add(article.id);
        } else {
          state.selected.delete(article.id);
        }
        updateSelectionUi();
      });

      var title = document.createElement("div");
      title.className = "title";
      var name = document.createElement("b");
      name.textContent = article.title;
      var meta = document.createElement("span");
      meta.textContent = article.sentences + " 句 · " + formatDate(article.createdAt);
      title.appendChild(name);
      title.appendChild(meta);

      var remove = document.createElement("button");
      remove.className = "danger";
      remove.textContent = "删除";
      remove.addEventListener("click", function () {
        if (!confirm("确定删除《" + article.title + "》吗？删除后无法恢复。")) return;
        removeIds([article.id], "已删除《" + article.title + "》");
      });

      row.appendChild(box);
      row.appendChild(title);
      row.appendChild(remove);
      listEl.appendChild(row);
    });

    updateSelectionUi();
  }

  function load() {
    setStatus("");
    return fetch("api/articles", { cache: "no-store" })
      .then(function (response) {
        if (response.status === 401) throw new Error("访问密钥无效，请使用设置页显示的完整链接");
        if (!response.ok) throw new Error("读取文章失败 (" + response.status + ")");
        return response.json();
      })
      .then(function (data) {
        state.articles = data.articles || [];
        var valid = new Set(state.articles.map(function (article) { return article.id; }));
        state.selected.forEach(function (id) {
          if (!valid.has(id)) state.selected.delete(id);
        });
        render();
      })
      .catch(function (error) {
        setStatus(error.message || "无法连接");
      });
  }

  function removeIds(ids, successText) {
    if (state.busy || ids.length === 0) return;
    if (ids.length > 1 && !confirm("确定删除选中的 " + ids.length + " 篇文章吗？删除后无法恢复。")) return;
    state.busy = true;
    updateSelectionUi();
    fetch("api/delete", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ ids: ids })
    })
      .then(function (response) {
        if (!response.ok) throw new Error("删除失败 (" + response.status + ")");
        return response.json();
      })
      .then(function (data) {
        ids.forEach(function (id) { state.selected.delete(id); });
        setStatus(successText || ("已删除 " + data.deleted + " 篇"));
        return load();
      })
      .catch(function (error) {
        setStatus(error.message || "删除失败");
      })
      .finally(function () {
        state.busy = false;
        updateSelectionUi();
      });
  }

  deleteEl.addEventListener("click", function () {
    removeIds(Array.from(state.selected), "");
  });

  allEl.addEventListener("change", function () {
    state.selected.clear();
    if (allEl.checked) {
      state.articles.forEach(function (article) { state.selected.add(article.id); });
    }
    render();
  });

  fileInput.addEventListener("change", function () {
    var count = fileInput.files ? fileInput.files.length : 0;
    fileHint.textContent = count > 0 ? ("已选择 " + count + " 个文件") : "支持 .txt，可多选";
    uploadEl.disabled = count === 0 || state.busy;
  });

  dropEl.addEventListener("dragover", function (event) {
    event.preventDefault();
    dropEl.classList.add("over");
  });
  dropEl.addEventListener("dragleave", function () {
    dropEl.classList.remove("over");
  });
  dropEl.addEventListener("drop", function (event) {
    event.preventDefault();
    dropEl.classList.remove("over");
    if (event.dataTransfer && event.dataTransfer.files && event.dataTransfer.files.length > 0) {
      fileInput.files = event.dataTransfer.files;
      fileInput.dispatchEvent(new Event("change"));
    }
  });

  createContentEl.addEventListener("input", updateCreateUi);

  createEl.addEventListener("click", function () {
    if (state.busy) return;
    var content = createContentEl.value;
    if (!content.trim()) return;

    state.busy = true;
    setCreateStatus("正在分句并翻译，请稍候…");
    updateCreateUi();
    updateSelectionUi();

    var form = new URLSearchParams();
    form.set("title", createTitleEl.value);
    form.set("content", content);

    fetch("api/create", {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded;charset=UTF-8" },
      body: form.toString()
    })
      .then(function (response) {
        return response.json()
          .catch(function () { return {}; })
          .then(function (data) {
            if (!response.ok) {
              throw new Error(data.error || ("创建失败 (" + response.status + ")"));
            }
            return data;
          });
      })
      .then(function (data) {
        var text = "已创建《" + data.title + "》，共 " + data.sentences + " 句";
        if (data.translationFailed) text += "（部分译文生成失败，可在手机里补全）";
        setCreateStatus(text);
        createTitleEl.value = "";
        createContentEl.value = "";
        return load();
      })
      .catch(function (error) {
        setCreateStatus(error.message || "创建失败");
      })
      .finally(function () {
        state.busy = false;
        updateCreateUi();
        updateSelectionUi();
        uploadEl.disabled = !(fileInput.files && fileInput.files.length > 0);
      });
  });

  uploadEl.addEventListener("click", function () {
    if (state.busy || !fileInput.files || fileInput.files.length === 0) return;
    var form = new FormData();
    Array.prototype.forEach.call(fileInput.files, function (file) {
      form.append("files", file, file.name);
    });

    state.busy = true;
    uploadEl.disabled = true;
    setStatus("正在上传并翻译，请稍候…");

    fetch("api/import", { method: "POST", body: form })
      .then(function (response) {
        if (!response.ok) throw new Error("导入失败 (" + response.status + ")");
        return response.json();
      })
      .then(function (data) {
        var text = "成功导入 " + data.imported + " 篇";
        if (data.failed > 0) {
          text += "，失败 " + data.failed + " 篇";
          var details = (data.results || [])
            .filter(function (item) { return !item.ok; })
            .map(function (item) { return item.name + "：" + item.error; });
          if (details.length > 0) text += "（" + details.join("；") + "）";
        }
        setStatus(text);
        fileInput.value = "";
        fileHint.textContent = "支持 .txt，可多选";
        return load();
      })
      .catch(function (error) {
        setStatus(error.message || "导入失败");
      })
      .finally(function () {
        state.busy = false;
        uploadEl.disabled = !(fileInput.files && fileInput.files.length > 0);
        updateSelectionUi();
      });
  });

  updateCreateUi();
  load();
})();
</script>
</body>
</html>
""".trimIndent()
}
