/* Iraqi Education Platform - Admin Control Center SPA (RTL Arabic, XSS-safe DOM bindings, in-memory Bearer token) */
(() => {
  "use strict";

  // Security: Keep Bearer token exclusively in JS memory (never localStorage / sessionStorage)
  let authToken = null;
  let currentAdmin = null;
  let currentSection = "dashboard";
  let taxonomyCache = null;

  const SECTIONS = [
    { id: "dashboard", label: "لوحة المعلومات", perm: "dashboard.view" },
    { id: "students", label: "إدارة الطلاب", perm: "students.view" },
    { id: "curricula", label: "إدارة المناهج", perm: "curriculum.view" },
    { id: "workflow", label: "مراجعة المحتوى", perm: "content.review" },
    { id: "ocr", label: "معالجة OCR والملفات", perm: "content.review" },
    { id: "subscriptions", label: "الاشتراكات والأكواد", perm: "subscriptions.view" },
    { id: "notifications", label: "الإشعارات", perm: "notifications.send" },
    { id: "chats", label: "المحادثات", perm: "chats.manage" },
    { id: "leaderboard_security", label: "نزاهة الترتيب ومراجعة الغش", perm: "students.view" },
    { id: "rbac", label: "الصلاحيات وسجل العمليات", perm: "audit.view" },
  ];

  const WORKFLOW_LABELS = {
    NEW: "جديد",
    PROCESSING: "قيد المعالجة",
    NEEDS_REVIEW: "يحتاج مراجعة",
    APPROVED: "معتمد",
    PUBLISHED: "منشور",
    REJECTED: "مرفوض",
  };

  function el(tag, attrs = {}, children = []) {
    const node = document.createElement(tag);
    for (const [k, v] of Object.entries(attrs || {})) {
      if (v === null || v === undefined) continue;
      if (k === "class") node.className = v;
      else if (k === "text") node.textContent = String(v);
      else if (k.startsWith("on") && typeof v === "function") {
        node.addEventListener(k.slice(2).toLowerCase(), v);
      } else if (k === "checked") node.checked = Boolean(v);
      else if (k === "disabled") node.disabled = Boolean(v);
      else if (k === "value") node.value = String(v);
      else if (k === "href") {
        const s = String(v).trim();
        if (/^(https?:\/\/|\/)/i.test(s)) node.setAttribute("href", s);
      } else {
        node.setAttribute(k, String(v));
      }
    }
    const list = Array.isArray(children) ? children : [children];
    for (const ch of list) {
      if (ch === null || ch === undefined) continue;
      node.appendChild(typeof ch === "string" || typeof ch === "number" ? document.createTextNode(String(ch)) : ch);
    }
    return node;
  }

  function clear(node) {
    while (node.firstChild) node.removeChild(node.firstChild);
  }

  function showToast(msg, isError = false) {
    const box = document.getElementById("toast-container");
    const t = el("div", { class: isError ? "toast error" : "toast", text: msg });
    box.appendChild(t);
    setTimeout(() => t.remove(), 3500);
  }

  function hasPerm(perm) {
    if (!currentAdmin) return false;
    if (currentAdmin.admin_role === "SUPER_ADMIN") return true;
    return Array.isArray(currentAdmin.permissions) && currentAdmin.permissions.includes(perm);
  }

  async function api(path, options = {}) {
    const headers = Object.assign({}, options.headers || {});
    if (authToken) headers["Authorization"] = "Bearer " + authToken;
    if (options.body && typeof options.body === "object" && !(options.body instanceof ArrayBuffer)) {
      headers["Content-Type"] = "application/json";
      options.body = JSON.stringify(options.body);
    }
    const res = await fetch(path, Object.assign({}, options, { headers }));
    const text = await res.text();
    let json = {};
    try {
      json = text ? JSON.parse(text) : {};
    } catch {
      json = { error: text };
    }
    if (!res.ok) {
      throw new Error(json.error || `HTTP ${res.status}`);
    }
    return json;
  }

  async function initAuthScreen() {
    const setupNotice = document.getElementById("setup-notice");
    const setupName = document.getElementById("setup-name-group");
    const submitBtn = document.getElementById("auth-submit-btn");
    const form = document.getElementById("auth-form");
    const errBox = document.getElementById("auth-error");

    let needsSetup = false;
    try {
      const st = await api("/api/v1/auth/status");
      needsSetup = Boolean(st.needs_initial_setup);
    } catch {
      needsSetup = false;
    }

    if (needsSetup) {
      setupNotice.classList.remove("hidden");
      setupName.classList.remove("hidden");
      submitBtn.textContent = "إنشاء حساب المدير العام والدخول";
    } else {
      setupNotice.classList.add("hidden");
      setupName.classList.add("hidden");
      submitBtn.textContent = "تسجيل الدخول";
    }

    form.onsubmit = async (ev) => {
      ev.preventDefault();
      errBox.classList.add("hidden");
      const email = document.getElementById("auth-email").value.trim();
      const password = document.getElementById("auth-password").value;
      const displayName = document.getElementById("auth-name").value.trim();
      try {
        let data;
        if (needsSetup) {
          data = await api("/api/v1/auth/admin-setup", {
            method: "POST",
            body: { email, password, display_name_ar: displayName || "المدير العام" },
          });
        } else {
          data = await api("/api/v1/auth/login", {
            method: "POST",
            body: { email, password },
          });
          if (data.role !== "ADMIN") throw new Error("هذا الحساب لا يملك صلاحيات الإدارة");
        }
        authToken = data.token;
        currentAdmin = await api("/api/v1/admin/me");
        taxonomyCache = await api("/api/v1/catalog/taxonomy");
        enterPortal();
      } catch (err) {
        errBox.textContent = err.message;
        errBox.classList.remove("hidden");
      }
    };
  }

  function enterPortal() {
    document.getElementById("auth-screen").classList.add("hidden");
    document.getElementById("portal-shell").classList.remove("hidden");
    document.getElementById("admin-display-name").textContent = currentAdmin.display_name_ar || currentAdmin.email;
    document.getElementById("admin-role-badge").textContent = currentAdmin.admin_role;

    renderSidebar();
    const firstAllowed = SECTIONS.find((s) => hasPerm(s.perm)) || SECTIONS[0];
    navigateTo(firstAllowed.id);
  }

  function renderSidebar() {
    const nav = document.getElementById("sidebar-nav");
    clear(nav);
    for (const sec of SECTIONS) {
      if (!hasPerm(sec.perm)) continue;
      const btn = el("button", {
        type: "button",
        class: "nav-item" + (sec.id === currentSection ? " active" : ""),
        text: sec.label,
        onclick: () => {
          document.getElementById("sidebar").classList.remove("open");
          navigateTo(sec.id);
        },
      });
      nav.appendChild(btn);
    }
  }

  async function navigateTo(sectionId) {
    currentSection = sectionId;
    renderSidebar();
    const meta = SECTIONS.find((s) => s.id === sectionId) || SECTIONS[0];
    document.getElementById("page-title").textContent = meta.label;
    const ws = document.getElementById("workspace");
    clear(ws);
    ws.appendChild(el("div", { class: "card", text: "جاري تحميل البيانات..." }));

    try {
      if (sectionId === "dashboard") await renderDashboard(ws);
      else if (sectionId === "students") await renderStudents(ws);
      else if (sectionId === "curricula") await renderCurricula(ws);
      else if (sectionId === "workflow") await renderWorkflow(ws);
      else if (sectionId === "ocr") await renderOcrQueue(ws);
      else if (sectionId === "subscriptions") await renderSubscriptions(ws);
      else if (sectionId === "notifications") await renderNotifications(ws);
      else if (sectionId === "chats") await renderChats(ws);
      else if (sectionId === "leaderboard_security") await renderLeaderboardSecurity(ws);
      else if (sectionId === "rbac") await renderRbacAndAudit(ws);
    } catch (err) {
      clear(ws);
      ws.appendChild(el("div", { class: "error-banner", text: "خطأ: " + err.message }));
    }
  }

  // 1. Dashboard
  async function renderDashboard(ws) {
    const data = await api("/api/v1/admin/dashboard");
    const k = data.kpis;
    clear(ws);

    const kpiDefs = [
      ["إجمالي الطلاب", k.total_students, `النشطون: ${k.active_students} • المحظورون: ${k.banned_students}`],
      ["الطلاب النشطون", k.active_students, "حسابات فعالة"],
      ["الطلاب الجدد (7 أيام)", k.new_students_7d, "انضمام حديث"],
      ["الاشتراكات الفعالة", k.active_subscriptions, `الإجمالي: ${k.total_subscriptions}`],
      ["الإيرادات المسجلة", `${Number(k.recorded_revenue_iqd).toLocaleString("en-US")} د.ع`, "سجل الاشتراكات"],
      ["الاختبارات", k.total_exams, "أرشيف وزاري ومدرسي"],
      ["الأسئلة", k.total_questions, `الكتب المنهجية: ${k.total_textbooks}`],
      ["المحتوى الناقص", k.missing_content_count, "عناصر تحتاج معالجة/فهرسة"],
    ];

    ws.appendChild(
      el(
        "div",
        { class: "grid-kpis" },
        kpiDefs.map(([label, val, sub]) =>
          el("div", { class: "kpi-card" }, [
            el("div", { class: "kpi-label", text: label }),
            el("div", { class: "kpi-value", text: val }),
            el("div", { class: "kpi-sub", text: sub }),
          ])
        )
      )
    );

    // Stage stats + Workflow Summary
    const stagesCard = el("div", { class: "card" }, [
      el("h3", { class: "card-title", text: "الإحصائيات حسب المرحلة الدراسية" }),
      ...data.by_stage.map((st) => {
        const pct = Math.min(100, Math.round(((st.exams_count + st.textbooks_count) / Math.max(1, k.total_exams + k.total_textbooks)) * 100));
        return el("div", { style: "margin-bottom:10px" }, [
          el("div", { class: "toolbar", style: "justify-content:space-between" }, [
            el("strong", { text: st.name_ar }),
            el("span", { class: "muted", text: `${st.textbooks_count} كتاب • ${st.exams_count} اختبار • ${st.questions_count} سؤال • ${st.students_count} طالب` }),
          ]),
          el("div", { class: "progress-bar-bg", style: "margin-top:4px" }, [
            el("div", { class: "progress-bar-fill", style: `width:${Math.max(4, pct)}%` }),
          ]),
        ]);
      }),
    ]);

    const gapsCard = el("div", { class: "card" }, [
      el("h3", { class: "card-title", text: "رصد المحتوى الناقص ومسار النشر" }),
      el(
        "div",
        { class: "tabs-row", style: "margin-bottom:12px" },
        Object.entries(data.workflow_counts).map(([st, cnt]) =>
          el("span", { class: "pill pill-teal", text: `${WORKFLOW_LABELS[st] || st}: ${cnt}` })
        )
      ),
      ...(data.missing_content.gaps.length
        ? data.missing_content.gaps.map((g) => el("div", { class: "info-banner", text: "• " + g.label_ar }))
        : [el("div", { class: "pill pill-success", text: "لا توجد نواقص حرجة حالياً" })]),
    ]);

    ws.appendChild(el("div", { class: "grid-2" }, [stagesCard, gapsCard]));

    // Grade table
    const gradeTable = el("table", {}, [
      el("thead", {}, el("tr", {}, ["الصف الدراسي", "المرحلة", "الكتب", "الاختبارات", "الأسئلة", "الطلاب", "الحالة"].map((h) => el("th", { text: h })))),
      el(
        "tbody",
        {},
        data.by_grade.map((g) =>
          el("tr", {}, [
            el("td", { text: g.name_ar }),
            el("td", { text: g.stage_ar }),
            el("td", { text: g.textbooks_count }),
            el("td", { text: g.exams_count }),
            el("td", { text: g.questions_count }),
            el("td", { text: g.students_count }),
            el("td", {}, el("span", { class: g.is_active ? "pill pill-success" : "pill pill-warning", text: g.is_active ? "مفعّل" : "قيد الإضافة" })),
          ])
        )
      ),
    ]);
    ws.appendChild(el("div", { class: "card" }, [el("h3", { class: "card-title", text: "الإحصائيات حسب الصف الدراسي" }), el("div", { class: "table-wrap" }, gradeTable)]));
  }

  // 2. Student Management
  async function renderStudents(ws) {
    let query = "";
    let statusFilter = "";
    clear(ws);

    const searchInput = el("input", { type: "search", placeholder: "ابحث بالاسم أو الهاتف أو البريد أو المحافظة..." });
    const statusSel = el("select", {}, [
      el("option", { value: "", text: "كل الحالات" }),
      el("option", { value: "ACTIVE", text: "النشطون فقط" }),
      el("option", { value: "BANNED", text: "المحظورون فقط" }),
    ]);
    const listContainer = el("div", { class: "card" });

    async function loadList() {
      const qs = new URLSearchParams();
      if (query) qs.set("q", query);
      if (statusFilter) qs.set("status", statusFilter);
      const data = await api("/api/v1/admin/students?" + qs.toString());
      clear(listContainer);

      if (!data.items.length) {
        listContainer.appendChild(el("p", { class: "muted", text: "لا توجد حسابات طلبة مطابقة لخيارات البحث." }));
        return;
      }

      const tbl = el("table", {}, [
        el("thead", {}, el("tr", {}, ["الطالب", "التواصل", "الصف والمحافظة", "الاختبارات", "الاشتراك", "الحالة", "إجراءات"].map((h) => el("th", { text: h })))),
        el(
          "tbody",
          {},
          data.items.map((st) => {
            const actions = el("div", { class: "toolbar" }, [
              el("button", { class: "btn btn-sm btn-soft", text: "الملف والاختبارات", onclick: () => openStudentModal(st.user_id, loadList) }),
            ]);
            if (hasPerm("students.manage")) {
              actions.appendChild(
                st.is_active
                  ? el("button", {
                      class: "btn btn-sm btn-danger",
                      text: "حظر",
                      onclick: async () => {
                        await api(`/api/v1/admin/students/${st.user_id}/ban`, { method: "POST", body: { reason: "إجراء إداري" } });
                        showToast("تم حظر الطالب");
                        loadList();
                      },
                    })
                  : el("button", {
                      class: "btn btn-sm btn-success",
                      text: "إعادة تفعيل",
                      onclick: async () => {
                        await api(`/api/v1/admin/students/${st.user_id}/reactivate`, { method: "POST", body: {} });
                        showToast("تمت إعادة تفعيل الحساب");
                        loadList();
                      },
                    })
              );
            }
            return el("tr", {}, [
              el("td", { text: st.full_name_ar }),
              el("td", { text: st.phone || st.email || "—" }),
              el("td", { text: `${st.grade_ar || "غير محدد"} • ${st.governorate_ar || "—"}` }),
              el("td", { text: `${st.quizzes_count} (معدل ${st.avg_score || 0}%)` }),
              el("td", {}, el("span", { class: st.active_plan_code ? "pill pill-teal" : "pill pill-warning", text: st.active_plan_code || "مجاني" })),
              el("td", {}, el("span", { class: st.is_active ? "pill pill-success" : "pill pill-danger", text: st.is_active ? "نشط" : "محظور" })),
              el("td", {}, actions),
            ]);
          })
        ),
      ]);
      listContainer.appendChild(el("div", { class: "table-wrap" }, tbl));
    }

    const searchBtn = el("button", {
      class: "btn btn-primary",
      text: "بحث",
      onclick: () => {
        query = searchInput.value.trim();
        statusFilter = statusSel.value;
        loadList();
      },
    });

    ws.appendChild(el("div", { class: "card" }, [el("div", { class: "form-grid" }, [searchInput, statusSel, searchBtn])]));
    ws.appendChild(listContainer);
    await loadList();
  }

  async function openStudentModal(userId, onUpdated) {
    const data = await api(`/api/v1/admin/students/${userId}`);
    const st = data.student;
    const body = document.getElementById("modal-body");
    document.getElementById("modal-title").textContent = `ملف الطالب: ${st.full_name_ar || st.email || userId}`;
    clear(body);

    body.appendChild(
      el("div", { class: "info-banner", text: `الحالة: ${st.is_active ? "نشط" : "محظور"} • الصف: ${st.grade_ar || "—"} • النقاط: ${st.total_points || 0}` })
    );

    if (hasPerm("subscriptions.manage")) {
      const subBtns = el("div", { class: "toolbar", style: "margin-bottom:12px" }, [
        el("button", {
          class: "btn btn-sm btn-primary",
          text: "تفعيل PLUS سنوي",
          onclick: async () => {
            await api(`/api/v1/admin/students/${userId}/subscription`, { method: "POST", body: { action: "ACTIVATE", plan_code: "PLUS_YEARLY" } });
            showToast("تم تفعيل اشتراك PLUS للطالب");
            openStudentModal(userId, onUpdated);
            onUpdated();
          },
        }),
        el("button", {
          class: "btn btn-sm btn-soft",
          text: "تمديد 30 يوماً",
          onclick: async () => {
            try {
              await api(`/api/v1/admin/students/${userId}/subscription`, { method: "POST", body: { action: "EXTEND", duration_days: 30 } });
              showToast("تم تمديد الاشتراك");
              openStudentModal(userId, onUpdated);
            } catch (e) {
              showToast(e.message, true);
            }
          },
        }),
        el("button", {
          class: "btn btn-sm btn-danger",
          text: "إلغاء الاشتراك",
          onclick: async () => {
            try {
              await api(`/api/v1/admin/students/${userId}/subscription`, { method: "POST", body: { action: "CANCEL" } });
              showToast("تم إلغاء الاشتراك");
              openStudentModal(userId, onUpdated);
              onUpdated();
            } catch (e) {
              showToast(e.message, true);
            }
          },
        }),
      ]);
      body.appendChild(subBtns);
    }

    body.appendChild(el("h4", { text: `سجل الاختبارات (${data.quiz_history.length})` }));
    if (!data.quiz_history.length) {
      body.appendChild(el("p", { class: "muted", text: "لا توجد اختبارات مسجلة لهذا الطالب بعد." }));
    } else {
      body.appendChild(
        el(
          "table",
          {},
          [
            el("thead", {}, el("tr", {}, ["المادة", "النمط", "الدرجة", "النقاط", "التاريخ"].map((h) => el("th", { text: h })))),
            el(
              "tbody",
              {},
              data.quiz_history.map((q) =>
                el("tr", {}, [
                  el("td", { text: q.subject_ar || "عام" }),
                  el("td", { text: q.mode }),
                  el("td", { text: `${q.score_percent}% (${q.correct_count}/${q.total_questions})` }),
                  el("td", { text: q.points_earned }),
                  el("td", { text: q.graded_at }),
                ])
              )
            ),
          ]
        )
      );
    }

    document.getElementById("modal-backdrop").classList.remove("hidden");
  }

  // 3. Curriculum & Authoring
  async function renderCurricula(ws) {
    taxonomyCache = await api("/api/v1/catalog/taxonomy");
    const sourcesResp = await api("/api/v1/admin/sources");
    const booksResp = await api("/api/v1/textbooks");
    clear(ws);

    const canManage = hasPerm("curriculum.manage");
    const canReview = hasPerm("content.review");
    const gradeOpts = () => taxonomyCache.grades.map((g) => el("option", { value: g.code, text: g.name_ar }));
    const subjOpts = () => taxonomyCache.subjects.map((s) => el("option", { value: s.code, text: s.name_ar }));
    const srcOpts = () => sourcesResp.items.map((s) => el("option", { value: s.code, text: `${s.source_name} (${s.classification})` }));

    if (canManage) {
      // Grade + Subject cards
      const gStage = el("select", {}, taxonomyCache.stages.map((s) => el("option", { value: s.code, text: s.name_ar })));
      const gCode = el("input", { placeholder: "مثال: G05_PRI" });
      const gName = el("input", { placeholder: "الخامس الابتدائي" });
      const gradeCard = el("div", { class: "card" }, [
        el("h3", { class: "card-title", text: "إضافة / تفعيل صف دراسي" }),
        el("div", { class: "form-stack" }, [
          gStage, gCode, gName,
          el("button", {
            class: "btn btn-primary",
            text: "حفظ الصف",
            onclick: async () => {
              await api("/api/v1/admin/grades", { method: "POST", body: { stage_code: gStage.value, code: gCode.value, name_ar: gName.value, is_active: true } });
              showToast("تم حفظ الصف الدراسي");
              renderCurricula(ws);
            },
          }),
        ]),
      ]);

      const sCode = el("input", { placeholder: "رمز المادة: PHILOSOPHY" });
      const sName = el("input", { placeholder: "اسم المادة: الفلسفة" });
      const subjCard = el("div", { class: "card" }, [
        el("h3", { class: "card-title", text: "إضافة مادة دراسية" }),
        el("div", { class: "form-stack" }, [
          sCode, sName,
          el("button", {
            class: "btn btn-primary",
            text: "إضافة المادة",
            onclick: async () => {
              await api("/api/v1/admin/subjects", { method: "POST", body: { code: sCode.value, name_ar: sName.value } });
              showToast("تمت إضافة المادة");
              renderCurricula(ws);
            },
          }),
        ]),
      ]);
      ws.appendChild(el("div", { class: "grid-2" }, [gradeCard, subjCard]));

      // Add Curriculum & Add Textbook + PDF Upload
      const cGrade = el("select", {}, gradeOpts());
      const cSubj = el("select", {}, subjOpts());
      const cBranch = el("select", {}, taxonomyCache.branches.map((b) => el("option", { value: b.code, text: b.name_ar })));
      const cNotes = el("input", { placeholder: "ملاحظات المنهج وسنة الإصدار" });
      const curCard = el("div", { class: "card" }, [
        el("h3", { class: "card-title", text: "إضافة منهج دراسي" }),
        el("div", { class: "form-stack" }, [
          cGrade, cBranch, cSubj, cNotes,
          el("button", {
            class: "btn btn-primary",
            text: "إنشاء المنهج",
            onclick: async () => {
              const res = await api("/api/v1/admin/curricula", { method: "POST", body: { grade_code: cGrade.value, branch_code: cBranch.value, subject_code: cSubj.value, effective_from_year: 2026, change_notes_ar: cNotes.value } });
              showToast(`تم إنشاء المنهج (${res.code})`);
            },
          }),
        ]),
      ]);

      const tbTitle = el("input", { placeholder: "عنوان الكتاب المنهجي الرسمي" });
      const tbGrade = el("select", {}, gradeOpts());
      const tbSubj = el("select", {}, subjOpts());
      const tbSrc = el("select", {}, srcOpts());
      const tbFile = el("input", { type: "file", accept: "application/pdf,.pdf" });
      const bookCard = el("div", { class: "card" }, [
        el("h3", { class: "card-title", text: "إضافة كتاب ورفع ملف PDF" }),
        el("div", { class: "form-stack" }, [
          tbTitle, tbGrade, tbSubj, tbSrc, tbFile,
          el("button", {
            class: "btn btn-primary",
            text: "حفظ الكتاب ورفع PDF",
            onclick: async () => {
              const created = await api("/api/v1/admin/textbooks", {
                method: "POST",
                body: { title_ar: tbTitle.value, grade_code: tbGrade.value, branch_code: "GENERAL", subject_code: tbSubj.value, source_code: tbSrc.value, edition_year: 2026 },
              });
              if (tbFile.files && tbFile.files[0]) {
                const f = tbFile.files[0];
                const b64 = await new Promise((resolve, reject) => {
                  const r = new FileReader();
                  r.onload = () => resolve(String(r.result));
                  r.onerror = reject;
                  r.readAsDataURL(f);
                });
                await api("/api/v1/admin/textbooks/upload-pdf", {
                  method: "POST",
                  body: { textbook_id: created.id, filename: f.name, pdf_base64: b64 },
                });
              }
              showToast("تمت إضافة الكتاب وإدراجه في مراجعة المحتوى");
              renderCurricula(ws);
            },
          }),
        ]),
      ]);
      ws.appendChild(el("div", { class: "grid-2" }, [curCard, bookCard]));

      // Add Chapter
      const chBook = el("select", {}, booksResp.items.slice(0, 40).map((b) => el("option", { value: b.id, text: `${b.title_ar} (${b.grade_code})` })));
      const chNum = el("input", { type: "number", value: "1", placeholder: "رقم الفصل" });
      const chTitle = el("input", { placeholder: "اسم الفصل (مثال: الفصل الأول — المتسعات)" });
      ws.appendChild(
        el("div", { class: "card" }, [
          el("h3", { class: "card-title", text: "إضافة فصل إلى كتاب" }),
          el("div", { class: "form-grid" }, [
            chBook, chNum, chTitle,
            el("button", {
              class: "btn btn-primary",
              text: "إضافة الفصل",
              onclick: async () => {
                await api(`/api/v1/admin/textbooks/${chBook.value}/chapters`, {
                  method: "POST",
                  body: { chapter_number: Number(chNum.value), title_ar: chTitle.value },
                });
                showToast("تمت إضافة الفصل للكتاب");
                chTitle.value = "";
              },
            }),
          ]),
        ])
      );
    }

    // Add Question & Model Solution
    if (hasPerm("curriculum.author_questions")) {
      const qGrade = el("select", {}, gradeOpts());
      const qSubj = el("select", {}, subjOpts());
      const qType = el("select", {}, [
        ["MCQ", "اختيار من متعدد"], ["TRUE_FALSE", "صح وخطأ"], ["DEFINITION", "تعاريف"],
        ["REASONING", "تعاليل"], ["MATH_PROBLEM", "مسألة رياضية"], ["CHEMISTRY_PROBLEM", "مسألة كيميائية"], ["ESSAY", "سؤال مقالي"],
      ].map(([v, t]) => el("option", { value: v, text: t })));
      const qSrc = el("select", {}, srcOpts());
      const qText = el("textarea", { rows: "2", placeholder: "نص السؤال المنهجي أو الوزاري..." });
      const qAns = el("textarea", { rows: "2", placeholder: "الحل النموذجي المعتمد..." });
      const qExp = el("input", { placeholder: "شرح الإجابة وخطوات الحل (اختياري)" });
      ws.appendChild(
        el("div", { class: "card" }, [
          el("h3", { class: "card-title", text: "إضافة سؤال وحل نموذجي (يُدرج للمراجعة قبل النشر)" }),
          el("div", { class: "form-stack" }, [
            el("div", { class: "form-grid" }, [qGrade, qSubj, qType, qSrc]),
            qText, qAns, qExp,
            el("button", {
              class: "btn btn-primary",
              text: "حفظ السؤال وإرساله للمراجعة",
              onclick: async () => {
                await api("/api/v1/admin/questions", {
                  method: "POST",
                  body: {
                    grade_code: qGrade.value, branch_code: "GENERAL", subject_code: qSubj.value,
                    question_type: qType.value, source_code: qSrc.value,
                    question_text_ar: qText.value, answer_text_ar: qAns.value, explanation_ar: qExp.value,
                  },
                });
                showToast("تم حفظ السؤال وإرساله إلى طابور المراجعة");
                qText.value = ""; qAns.value = ""; qExp.value = "";
              },
            }),
          ]),
        ])
      );
    }

    // Sources Review Table
    const srcTbl = el("table", {}, [
      el("thead", {}, el("tr", {}, ["المصدر", "الجهة", "التصنيف الحالي", canReview ? "تحديث المراجعة" : "—"].map((h) => el("th", { text: h })))),
      el(
        "tbody",
        {},
        sourcesResp.items.map((src) => {
          const sel = el("select", {}, ["مصدر رسمي", "مصدر تعليمي موثوق", "مصدر غير رسمي يحتاج مراجعة", "محتوى غير مكتمل"].map((c) => el("option", { value: c, text: c })));
          sel.value = src.classification;
          return el("tr", {}, [
            el("td", { text: src.source_name }),
            el("td", { text: src.authority_name }),
            el("td", {}, el("span", { class: "pill pill-teal", text: src.classification })),
            el("td", {}, canReview
              ? el("div", { class: "toolbar" }, [
                  sel,
                  el("button", {
                    class: "btn btn-sm btn-primary",
                    text: "اعتماد",
                    onclick: async () => {
                      await api("/api/v1/admin/sources/review", { method: "POST", body: { source_id: src.id, classification: sel.value } });
                      showToast("تم تحديث تصنيف المصدر");
                      renderCurricula(ws);
                    },
                  }),
                ])
              : el("span", { class: "muted", text: "للقراءة فقط" })
            ),
          ]);
        })
      ),
    ]);
    ws.appendChild(el("div", { class: "card" }, [el("h3", { class: "card-title", text: "مراجعة واعتماد المصادر" }), el("div", { class: "table-wrap" }, srcTbl)]));
  }

  // 4. Content Pre-Publish Review Workflow
  async function renderWorkflow(ws) {
    let activeStatus = "";
    clear(ws);
    const listBox = el("div", { class: "card" });

    async function loadQueue() {
      const qs = activeStatus ? `?status=${encodeURIComponent(activeStatus)}` : "";
      const data = await api("/api/v1/admin/content-queue" + qs);
      clear(listBox);
      if (!data.items.length) {
        listBox.appendChild(el("p", { class: "muted", text: "لا توجد عناصر في هذه المرحلة حالياً." }));
        return;
      }

      const tbl = el("table", {}, [
        el("thead", {}, el("tr", {}, ["العنوان", "النوع", "الصف/المادة", "الحالة", "إجراءات المراجعة والنشر"].map((h) => el("th", { text: h })))),
        el(
          "tbody",
          {},
          data.items.map((it) => {
            const btns = el("div", { class: "toolbar" });
            const allowedTransitions = [
              ["PROCESSING", "قيد المعالجة", "btn-soft", "content.review"],
              ["NEEDS_REVIEW", "يحتاج مراجعة", "btn-warning", "content.review"],
              ["APPROVED", "اعتماد", "btn-primary", "content.review"],
              ["PUBLISHED", "نشر مباشر", "btn-success", "content.publish"],
              ["REJECTED", "رفض", "btn-danger", "content.review"],
            ];
            for (const [target, lbl, cls, reqPerm] of allowedTransitions) {
              if (it.workflow_status !== target && hasPerm(reqPerm)) {
                btns.appendChild(
                  el("button", {
                    class: `btn btn-sm ${cls}`,
                    text: lbl,
                    onclick: async () => {
                      await api(`/api/v1/admin/content-queue/${it.id}/transition`, {
                        method: "POST",
                        body: { to_status: target },
                      });
                      showToast(`تم تغيير الحالة إلى ${WORKFLOW_LABELS[target]}`);
                      loadQueue();
                    },
                  })
                );
              }
            }
            const pillCls = it.workflow_status === "PUBLISHED" || it.workflow_status === "APPROVED"
              ? "pill-success"
              : it.workflow_status === "REJECTED" ? "pill-danger" : "pill-warning";
            return el("tr", {}, [
              el("td", { text: it.title_ar }),
              el("td", { text: it.entity_type }),
              el("td", { text: `${it.grade_code || "—"} • ${it.subject_code || "—"}` }),
              el("td", {}, el("span", { class: `pill ${pillCls}`, text: it.status_label_ar })),
              el("td", {}, btns),
            ]);
          })
        ),
      ]);
      listBox.appendChild(el("div", { class: "table-wrap" }, tbl));
    }

    const tabs = el("div", { class: "tabs-row" });
    [["", "الكل"], ...Object.entries(WORKFLOW_LABELS)].forEach(([code, label]) => {
      const chip = el("button", {
        class: "tab-chip" + (code === activeStatus ? " active" : ""),
        text: label,
        onclick: () => {
          activeStatus = code;
          Array.from(tabs.children).forEach((c, idx) => c.classList.toggle("active", (idx === 0 && code === "") || Object.keys(WORKFLOW_LABELS)[idx - 1] === code));
          loadQueue();
        },
      });
      tabs.appendChild(chip);
    });
    ws.appendChild(el("div", { class: "card" }, [el("h3", { class: "card-title", text: "تصفية حالات المراجعة قبل النشر" }), tabs]));
    ws.appendChild(listBox);
    await loadQueue();
  }

  // 5. Subscriptions & Revenue
  async function renderSubscriptions(ws) {
    const data = await api("/api/v1/admin/subscriptions/overview");
    clear(ws);
    const canManage = hasPerm("subscriptions.manage");

    ws.appendChild(
      el("div", { class: "grid-kpis" }, [
        el("div", { class: "kpi-card" }, [el("div", { class: "kpi-label", text: "إجمالي الإيرادات المسجلة" }), el("div", { class: "kpi-value", text: `${Number(data.total_revenue_iqd).toLocaleString("en-US")} د.ع` })]),
        el("div", { class: "kpi-card" }, [el("div", { class: "kpi-label", text: "عدد الباقات" }), el("div", { class: "kpi-value", text: data.plans.length })]),
        el("div", { class: "kpi-card" }, [el("div", { class: "kpi-label", text: "أكواد التفعيل" }), el("div", { class: "kpi-value", text: data.codes.length })]),
      ])
    );

    // Pricing Cards
    const plansBox = el("div", { class: "card" }, [
      el("h3", { class: "card-title", text: "تسعير الباقات (IQD)" }),
      el(
        "div",
        { class: "grid-2" },
        data.plans.map((p) => {
          const priceIn = el("input", { type: "number", value: p.price_iqd });
          const daysIn = el("input", { type: "number", value: p.duration_days });
          return el("div", { class: "card" }, [
            el("strong", { text: `${p.title_ar} (${p.plan_code})` }),
            el("div", { class: "form-grid", style: "margin-top:8px" }, [
              el("div", { class: "field-group" }, [el("label", { text: "السعر (د.ع)" }), priceIn]),
              el("div", { class: "field-group" }, [el("label", { text: "المدة (أيام)" }), daysIn]),
            ]),
            canManage
              ? el("button", {
                  class: "btn btn-sm btn-primary",
                  style: "margin-top:8px",
                  text: "تحديث السعر",
                  onclick: async () => {
                    await api("/api/v1/admin/subscriptions/plans", {
                      method: "POST",
                      body: { plan_code: p.plan_code, title_ar: p.title_ar, price_iqd: Number(priceIn.value), duration_days: Number(daysIn.value) },
                    });
                    showToast("تم تحديث سعر الباقة");
                    renderSubscriptions(ws);
                  },
                })
              : null,
          ]);
        })
      ),
    ]);
    ws.appendChild(plansBox);

    if (canManage) {
      const codePlan = el("select", {}, data.plans.map((p) => el("option", { value: p.plan_code, text: p.title_ar })));
      const codeCount = el("input", { type: "number", value: "5", min: "1", max: "50" });
      const generatedOut = el("div", { class: "info-banner hidden" });

      const stuUid = el("input", { type: "number", placeholder: "معرف الطالب (User ID)" });
      const stuAction = el("select", {}, [
        ["ACTIVATE", "تفعيل PLUS"],
        ["EXTEND", "تمديد الاشتراك (+30 يوم)"],
        ["CANCEL", "إلغاء الاشتراك"],
      ].map(([v, t]) => el("option", { value: v, text: t })));
      const stuPlan = el("select", {}, data.plans.map((p) => el("option", { value: p.plan_code, text: p.title_ar })));

      ws.appendChild(
        el("div", { class: "grid-2" }, [
          el("div", { class: "card" }, [
            el("h3", { class: "card-title", text: "إنشاء أكواد تفعيل PLUS" }),
            el("div", { class: "form-stack" }, [
              codePlan, codeCount,
              el("button", {
                class: "btn btn-primary",
                text: "توليد الأكواد الآن",
                onclick: async () => {
                  const res = await api("/api/v1/admin/subscriptions/codes/generate", {
                    method: "POST",
                    body: { plan_code: codePlan.value, count: Number(codeCount.value) },
                  });
                  generatedOut.textContent = "الأكواد الجديدة: " + res.codes.join("  |  ");
                  generatedOut.classList.remove("hidden");
                  showToast(`تم توليد ${res.codes.length} كود`);
                },
              }),
              generatedOut,
            ]),
          ]),
          el("div", { class: "card" }, [
            el("h3", { class: "card-title", text: "تفعيل / تمديد / إلغاء اشتراك طالب" }),
            el("div", { class: "form-stack" }, [
              stuUid, stuAction, stuPlan,
              el("button", {
                class: "btn btn-primary",
                text: "تنفيذ الإجراء",
                onclick: async () => {
                  await api("/api/v1/admin/subscriptions/manage", {
                    method: "POST",
                    body: { user_id: Number(stuUid.value), action: stuAction.value, plan_code: stuPlan.value },
                  });
                  showToast("تم تحديث اشتراك الطالب");
                  renderSubscriptions(ws);
                },
              }),
            ]),
          ]),
        ])
      );
    }

    // Recent transactions
    ws.appendChild(
      el("div", { class: "card" }, [
        el("h3", { class: "card-title", text: "سجل العمليات المالية للاشتراكات" }),
        el(
          "div",
          { class: "table-wrap" },
          el("table", {}, [
            el("thead", {}, el("tr", {}, ["الطالب", "الباقة", "النوع", "المبلغ (د.ع)", "التاريخ"].map((h) => el("th", { text: h })))),
            el("tbody", {}, data.transactions.map((t) => el("tr", {}, [el("td", { text: t.student_name }), el("td", { text: t.plan_code }), el("td", { text: t.tx_type }), el("td", { text: Number(t.amount_iqd).toLocaleString("en-US") }), el("td", { text: t.created_at })]))),
          ])
        ),
      ])
    );
  }

  // 6. Notifications & Automated Rules
  async function renderNotifications(ws) {
    const data = await api("/api/v1/admin/notifications");
    clear(ws);

    const scopeSel = el("select", {}, [
      ["ALL", "إشعار عام لجميع الطلاب"],
      ["GRADE", "إشعار لصف معين"],
      ["SUBJECT", "إشعار لمادة معينة"],
      ["STUDENT", "إشعار لطالب محدد"],
    ].map(([v, t]) => el("option", { value: v, text: t })));
    const gradeSel = el("select", {}, taxonomyCache.grades.map((g) => el("option", { value: g.code, text: g.name_ar })));
    const subjSel = el("select", {}, taxonomyCache.subjects.map((s) => el("option", { value: s.code, text: s.name_ar })));
    const userIn = el("input", { type: "number", placeholder: "معرف الطالب (User ID)" });
    const titleIn = el("input", { placeholder: "عنوان الإشعار..." });
    const bodyIn = el("textarea", { rows: "2", placeholder: "نص الرسالة الإرشادية أو التنبيه..." });

    function updateScopeInputs() {
      gradeSel.classList.toggle("hidden", scopeSel.value !== "GRADE");
      subjSel.classList.toggle("hidden", scopeSel.value !== "SUBJECT");
      userIn.classList.toggle("hidden", scopeSel.value !== "STUDENT");
    }
    scopeSel.onchange = updateScopeInputs;
    updateScopeInputs();

    const sendCard = el("div", { class: "card" }, [
      el("h3", { class: "card-title", text: "إرسال إشعار موجه" }),
      el("div", { class: "form-stack" }, [
        scopeSel, gradeSel, subjSel, userIn, titleIn, bodyIn,
        el("button", {
          class: "btn btn-primary",
          text: "إرسال الإشعار الآن",
          onclick: async () => {
            const res = await api("/api/v1/admin/notifications/send", {
              method: "POST",
              body: {
                target_scope: scopeSel.value,
                target_grade_code: scopeSel.value === "GRADE" ? gradeSel.value : null,
                target_subject_code: scopeSel.value === "SUBJECT" ? subjSel.value : null,
                target_user_id: scopeSel.value === "STUDENT" ? Number(userIn.value) : null,
                title_ar: titleIn.value,
                body_ar: bodyIn.value,
              },
            });
            showToast(`تم إرسال الإشعار إلى ${res.recipients_count} مستلم`);
            renderNotifications(ws);
          },
        }),
      ]),
    ]);

    const autoCard = el("div", { class: "card" }, [
      el("h3", { class: "card-title", text: "قواعد الإشعارات التلقائية" }),
      ...data.auto_rules.map((r) =>
        el("div", { class: "card", style: "margin-bottom:8px" }, [
          el("div", { class: "toolbar", style: "justify-content:space-between" }, [
            el("div", {}, [
              el("strong", { text: r.title_ar }),
              el("div", { class: "muted", text: `${r.body_template_ar} (مرات التشغيل: ${r.trigger_count})` }),
            ]),
            el("div", { class: "toolbar" }, [
              el("button", {
                class: r.is_enabled ? "btn btn-sm btn-success" : "btn btn-sm btn-soft",
                text: r.is_enabled ? "مفعل ✓" : "معطل",
                onclick: async () => {
                  await api("/api/v1/admin/notifications/auto-rules", { method: "POST", body: { rule_code: r.rule_code, is_enabled: !r.is_enabled } });
                  renderNotifications(ws);
                },
              }),
              el("button", {
                class: "btn btn-sm btn-primary",
                text: "تشغيل فوري",
                onclick: async () => {
                  const res = await api("/api/v1/admin/notifications/auto-rules", { method: "POST", body: { rule_code: r.rule_code, is_enabled: true, trigger_now: true } });
                  showToast(`تم تشغيل القاعدة (${res.triggered_sent} إشعار)`);
                  renderNotifications(ws);
                },
              }),
            ]),
          ]),
        ])
      ),
    ]);

    ws.appendChild(el("div", { class: "grid-2" }, [sendCard, autoCard]));
    ws.appendChild(
      el("div", { class: "card" }, [
        el("h3", { class: "card-title", text: "سجل الحملات المرسلة" }),
        el(
          "div",
          { class: "table-wrap" },
          el("table", {}, [
            el("thead", {}, el("tr", {}, ["النطاق", "العنوان", "المستلمون", "التاريخ"].map((h) => el("th", { text: h })))),
            el("tbody", {}, data.campaigns.map((c) => el("tr", {}, [el("td", { text: c.target_scope }), el("td", { text: c.title_ar }), el("td", { text: c.recipients_count }), el("td", { text: c.created_at })]))),
          ])
        ),
      ])
    );
  }

  // 7. Admin <-> Student Chats
  async function renderChats(ws) {
    const data = await api("/api/v1/admin/chats");
    clear(ws);
    let selectedThread = data.threads[0]?.thread_id || null;

    const threadsCol = el("div", { class: "card" });
    const msgCol = el("div", { class: "card" });

    async function loadThread(tid) {
      selectedThread = tid;
      clear(msgCol);
      if (!tid) {
        msgCol.appendChild(el("p", { class: "muted", text: "اختر محادثة أو ابدأ محادثة جديدة مع طالب." }));
        return;
      }
      const res = await api(`/api/v1/admin/chats/${encodeURIComponent(tid)}`);
      const box = el(
        "div",
        { class: "chat-messages-box" },
        res.messages.map((m) =>
          el("div", { class: "chat-bubble " + (m.sender_role === "ADMIN" ? "admin" : "student") }, [
            el("div", { style: "font-size:0.75rem;opacity:0.85", text: `${m.sender_name_ar} • ${m.created_at}` }),
            el("div", { text: m.body_ar }),
          ])
        )
      );
      const replyIn = el("input", { placeholder: "اكتب رد الإدارة للطالب..." });
      const sendBtn = el("button", {
        class: "btn btn-primary",
        text: "إرسال الرد",
        onclick: async () => {
          if (!replyIn.value.trim()) return;
          await api(`/api/v1/admin/chats/${encodeURIComponent(tid)}/reply`, { method: "POST", body: { body_ar: replyIn.value.trim() } });
          replyIn.value = "";
          loadThread(tid);
        },
      });
      msgCol.appendChild(el("h3", { class: "card-title", text: `المحادثة: ${tid}` }));
      msgCol.appendChild(box);
      msgCol.appendChild(el("div", { class: "toolbar" }, [el("div", { style: "flex:1" }, replyIn), sendBtn]));
    }

    threadsCol.appendChild(el("h3", { class: "card-title", text: "محادثات الطلبة" }));
    if (!data.threads.length) {
      threadsCol.appendChild(el("p", { class: "muted", text: "لا توجد رسائل مفتوحة حالياً." }));
    } else {
      data.threads.forEach((th) => {
        threadsCol.appendChild(
          el(
            "div",
            {
              class: "chat-thread-item" + (th.thread_id === selectedThread ? " active" : ""),
              onclick: () => loadThread(th.thread_id),
            },
            [
              el("div", { class: "toolbar", style: "justify-content:space-between" }, [
                el("strong", { text: th.student_name || th.thread_id }),
                th.unread_count > 0 ? el("span", { class: "pill pill-danger", text: `${th.unread_count} جديد` }) : null,
              ]),
              el("div", { class: "muted", text: th.last_message_ar || "" }),
            ]
          )
        );
      });
    }

    const startUid = el("input", { type: "number", placeholder: "معرف الطالب (User ID)" });
    const startMsg = el("input", { placeholder: "رسالة بدء المحادثة..." });
    ws.appendChild(
      el("div", { class: "card" }, [
        el("h3", { class: "card-title", text: "بدء محادثة جديدة مع طالب" }),
        el("div", { class: "form-grid" }, [
          startUid, startMsg,
          el("button", {
            class: "btn btn-primary",
            text: "إرسال رسالة للطالب",
            onclick: async () => {
              const r = await api("/api/v1/admin/chats/start", { method: "POST", body: { student_user_id: Number(startUid.value), body_ar: startMsg.value } });
              showToast("تم فتح المحادثة وإرسال الرسالة");
              renderChats(ws);
            },
          }),
        ]),
      ])
    );

    ws.appendChild(el("div", { class: "chat-layout" }, [threadsCol, msgCol]));
    await loadThread(selectedThread);
  }

  // 8. RBAC Roles & Audit Logs
  async function renderRbacAndAudit(ws) {
    const rolesResp = await api("/api/v1/admin/roles");
    const logsResp = await api("/api/v1/admin/audit-logs");
    clear(ws);

    ws.appendChild(
      el("div", { class: "card" }, [
        el("h3", { class: "card-title", text: "مصفوفة الصلاحيات والأدوار الإدارية الخمسة" }),
        el(
          "div",
          { class: "table-wrap" },
          el("table", {}, [
            el("thead", {}, el("tr", {}, ["الدور", "الوصف", "الصلاحيات"].map((h) => el("th", { text: h })))),
            el(
              "tbody",
              {},
              rolesResp.roles.map((r) =>
                el("tr", {}, [
                  el("td", {}, [el("strong", { text: r.title_ar }), el("div", { class: "muted", text: r.code })]),
                  el("td", { text: r.description_ar }),
                  el("td", { text: r.permissions.join(" • ") }),
                ])
              )
            ),
          ])
        ),
      ])
    );

    if (hasPerm("admins.manage")) {
      const staffResp = await api("/api/v1/admin/staff");
      const stName = el("input", { placeholder: "الاسم الكامل للموظف" });
      const stEmail = el("input", { type: "email", placeholder: "staff@iraqiedu.iq" });
      const stPass = el("input", { type: "password", placeholder: "كلمة المرور (8+ أحرف)" });
      const stRole = el("select", {}, rolesResp.roles.map((r) => el("option", { value: r.code, text: r.title_ar })));

      ws.appendChild(
        el("div", { class: "card" }, [
          el("h3", { class: "card-title", text: "إدارة فريق الإدارة وتوزيع الأدوار" }),
          el("div", { class: "form-grid", style: "margin-bottom:12px" }, [
            stName, stEmail, stPass, stRole,
            el("button", {
              class: "btn btn-primary",
              text: "إضافة / تحديث موظف",
              onclick: async () => {
                await api("/api/v1/admin/staff", {
                  method: "POST",
                  body: { display_name_ar: stName.value, email: stEmail.value, password: stPass.value, admin_role: stRole.value },
                });
                showToast("تم حفظ بيانات العضو الإداري");
                renderRbacAndAudit(ws);
              },
            }),
          ]),
          el(
            "div",
            { class: "table-wrap" },
            el("table", {}, [
              el("thead", {}, el("tr", {}, ["الاسم", "البريد", "الدور", "الحالة"].map((h) => el("th", { text: h })))),
              el(
                "tbody",
                {},
                staffResp.staff.map((m) =>
                  el("tr", {}, [
                    el("td", { text: m.display_name_ar || "—" }),
                    el("td", { text: m.email }),
                    el("td", {}, el("span", { class: "pill pill-teal", text: m.role_title_ar })),
                    el("td", {}, el("span", { class: m.is_active ? "pill pill-success" : "pill pill-danger", text: m.is_active ? "نشط" : "معطل" })),
                  ])
                )
              ),
            ])
          ),
        ])
      );
    }

    ws.appendChild(
      el("div", { class: "card" }, [
        el("h3", { class: "card-title", text: `سجل العمليات الكامل (AuditLogs — آخر ${logsResp.items.length})` }),
        el(
          "div",
          { class: "table-wrap" },
          el("table", {}, [
            el("thead", {}, el("tr", {}, ["المنفذ", "الدور", "العملية", "الكيان", "التفاصيل", "التوقيت"].map((h) => el("th", { text: h })))),
            el(
              "tbody",
              {},
              logsResp.items.map((l) =>
                el("tr", {}, [
                  el("td", { text: l.actor_name }),
                  el("td", { text: l.admin_role || "SYSTEM" }),
                  el("td", {}, el("span", { class: "pill pill-teal", text: l.action })),
                  el("td", { text: `${l.entity_type} #${l.entity_id || ""}` }),
                  el("td", { text: l.after_json || "—" }),
                  el("td", { text: l.created_at }),
                ])
              )
            ),
          ])
        ),
      ])
    );
  }

  // 9. Automated OCR Queue & Technical Review
  async function renderOcrQueue(ws) {
    const data = await api("/api/v1/admin/ocr/jobs");
    clear(ws);
    const srcPathInput = el("input", { placeholder: "مسار الصورة أو PDF داخل data/raw/..." });
    const examIdInput = el("input", { type: "number", placeholder: "رقم الامتحان (اختياري)" });
    const runNowCheck = el("input", { type: "checkbox", checked: true });

    ws.appendChild(
      el("div", { class: "card" }, [
        el("h3", { class: "card-title", text: "إدراج وتشغيل مهام استخلاص OCR الآلية" }),
        el("p", { class: "muted", text: "يتم تحويل المخرجات دائماً إلى مسودات قيد المراجعة (NEEDS_REVIEW) دون اعتماد أي جواب نموذجي تلقائياً." }),
        el("div", { class: "form-grid", style: "margin-bottom:10px" }, [
          srcPathInput,
          examIdInput,
          el("label", { class: "toolbar" }, [runNowCheck, el("span", { text: "تشغيل المعالجة فوراً" })]),
          el("button", {
            class: "btn btn-primary",
            text: "إضافة مهمة OCR",
            onclick: async () => {
              await api("/api/v1/admin/ocr/jobs/enqueue", {
                method: "POST",
                body: {
                  source_path: srcPathInput.value.trim(),
                  exam_id: examIdInput.value ? Number(examIdInput.value) : null,
                  run_immediately: runNowCheck.checked,
                },
              });
              showToast("تمت إضافة مهمة OCR بنجاح");
              renderOcrQueue(ws);
            },
          }),
          el("button", {
            class: "btn btn-soft",
            text: "معالجة جميع المهام المنتظرة",
            onclick: async () => {
              const r = await api("/api/v1/admin/ocr/jobs/run-batch", { method: "POST", body: { limit: 20 } });
              showToast(`تمت معالجة ${r.processed_count} مهمة`);
              renderOcrQueue(ws);
            },
          }),
        ]),
      ])
    );

    ws.appendChild(
      el("div", { class: "card" }, [
        el("h3", { class: "card-title", text: `سجل مهام OCR (${data.items.length})` }),
        el(
          "div",
          { class: "table-wrap" },
          el("table", {}, [
            el("thead", {}, el("tr", {}, ["المعرف", "المسار", "المحرك", "الحالة", "النص المستخلص", "تحويل للمراجعة"].map((h) => el("th", { text: h })))),
            el(
              "tbody",
              {},
              data.items.map((job) =>
                el("tr", {}, [
                  el("td", { text: `#${job.id}` }),
                  el("td", { text: job.source_path }),
                  el("td", { text: job.engine || "—" }),
                  el("td", {}, el("span", { class: "pill pill-teal", text: WORKFLOW_LABELS[job.status] || job.status })),
                  el("td", { text: (job.extracted_text_ar || job.error_message || "—").slice(0, 90) }),
                  el("td", {}, job.created_question_id
                    ? el("span", { class: "pill pill-success", text: `سؤال #${job.created_question_id}` })
                    : el("button", {
                        class: "btn btn-sm btn-primary",
                        text: "نقل لطابور الأسئلة",
                        onclick: async () => {
                          await api(`/api/v1/admin/ocr/jobs/${job.id}/promote`, {
                            method: "POST",
                            body: { grade_code: "G06_PRE", branch_code: "SCIENTIFIC", subject_code: "PHYSICS" },
                          });
                          showToast("تم إنشاء مسودة سؤال قيد المراجعة");
                          renderOcrQueue(ws);
                        },
                      })
                  ),
                ])
              )
            ),
          ])
        ),
      ])
    );
  }

  // 10. National Leaderboard Anti-Cheat & Suspicious Cases Review
  async function renderLeaderboardSecurity(ws) {
    const [suspData, compData] = await Promise.all([
      api("/api/v1/admin/leaderboard/suspicious"),
      api("/api/v1/admin/competitions"),
    ]);
    clear(ws);

    const counts = suspData.counts || {};
    ws.appendChild(
      el("div", { class: "kpi-grid" }, [
        el("div", { class: "kpi-card" }, [
          el("div", { class: "muted", text: "قيد المراجعة" }),
          el("strong", { text: String(counts.PENDING_REVIEW || 0) }),
        ]),
        el("div", { class: "kpi-card" }, [
          el("div", { class: "muted", text: "معتمدة بعد التحقق" }),
          el("strong", { text: String(counts.APPROVED || 0) }),
        ]),
        el("div", { class: "kpi-card" }, [
          el("div", { class: "muted", text: "مرفوضة ومستبعدة" }),
          el("strong", { text: String(counts.REJECTED || 0) }),
        ]),
        el("div", { class: "kpi-card" }, [
          el("div", { class: "muted", text: "المنافسات النشطة" }),
          el("strong", { text: String((compData.competitions || []).length) }),
        ]),
      ])
    );

    const items = suspData.items || [];
    ws.appendChild(
      el("div", { class: "card" }, [
        el("h3", { class: "card-title", text: `حالات الاشتباه ومراجعة نزاهة الاختبارات (${items.length})` }),
        el("p", {
          class: "muted",
          text: "تُعلق النقاط تلقائياً عند رصد سرعة غير منطقية أو وتيرة إرسال مفرطة أو تلاعب بنقاط العميل أو تكرار غير عادل.",
        }),
        items.length === 0
          ? el("p", { class: "muted", text: "لا توجد حالات اشتباه مسجلة حالياً." })
          : el(
              "div",
              { class: "table-wrap" },
              el("table", {}, [
                el(
                  "thead",
                  {},
                  el(
                    "tr",
                    {},
                    ["الحالة", "الطالب / المعرف", "السبب", "الخطورة", "البيانات المحسوبة", "الحالة", "الإجراء"].map((h) =>
                      el("th", { text: h })
                    )
                  )
                ),
                el(
                  "tbody",
                  {},
                  items.map((c) => {
                    const isPending = c.review_status === "PENDING_REVIEW";
                    const canReview = isPending && hasPerm("students.manage");
                    return el("tr", {}, [
                      el("td", { text: `#${c.id}` }),
                      el("td", {}, [
                        el("strong", { text: c.student_display_name || `طالب #${c.user_id}` }),
                        el("div", { class: "muted", text: `${c.governorate_ar || "—"} • ${c.grade_code || "—"}` }),
                      ]),
                      el("td", {}, [
                        el("span", { class: "pill pill-danger", text: c.reason_code }),
                        el("div", { class: "muted", text: c.details_ar || "" }),
                      ]),
                      el("td", { text: c.severity }),
                      el("td", {
                        text: `خادم: ${c.server_computed_points} • عميل: ${c.client_claimed_points} • ${c.duration_sec}ث`,
                      }),
                      el(
                        "td",
                        {},
                        el("span", {
                          class:
                            "pill " +
                            (c.review_status === "APPROVED"
                              ? "pill-success"
                              : c.review_status === "REJECTED"
                              ? "pill-danger"
                              : "pill-teal"),
                          text: c.review_status,
                        })
                      ),
                      el(
                        "td",
                        {},
                        canReview
                          ? el("div", { class: "toolbar" }, [
                              el("button", {
                                class: "btn btn-sm btn-primary",
                                text: "اعتماد النقاط",
                                onclick: async () => {
                                  await api(`/api/v1/admin/leaderboard/suspicious/${c.id}/review`, {
                                    method: "POST",
                                    body: { decision: "APPROVE", notes_ar: "تم التحقق يدوياً واعتماد النقاط" },
                                  });
                                  showToast(`تم اعتماد الحالة #${c.id}`);
                                  renderLeaderboardSecurity(ws);
                                },
                              }),
                              el("button", {
                                class: "btn btn-sm btn-danger",
                                text: "رفض واستبعاد",
                                onclick: async () => {
                                  await api(`/api/v1/admin/leaderboard/suspicious/${c.id}/review`, {
                                    method: "POST",
                                    body: { decision: "REJECT", notes_ar: "استبعاد النقاط لعدم مطابقة النزاهة" },
                                  });
                                  showToast(`تم رفض الحالة #${c.id}`);
                                  renderLeaderboardSecurity(ws);
                                },
                              }),
                            ])
                          : el("span", { class: "muted", text: c.review_notes_ar || c.review_status })
                      ),
                    ]);
                  })
                ),
              ])
            ),
      ])
    );

    ws.appendChild(
      el("div", { class: "card" }, [
        el("h3", { class: "card-title", text: "ملخص المنافسات الوطنية النشطة" }),
        el(
          "div",
          { class: "table-wrap" },
          el("table", {}, [
            el(
              "thead",
              {},
              el("tr", {}, ["المنافسة", "النوع", "الفترة", "النطاق", "المكافأة", "المشاركون"].map((h) => el("th", { text: h })))
            ),
            el(
              "tbody",
              {},
              (compData.competitions || []).map((comp) =>
                el("tr", {}, [
                  el("td", { text: comp.title_ar }),
                  el("td", {}, el("span", { class: "pill pill-teal", text: comp.competition_type })),
                  el("td", { text: comp.period_label_ar }),
                  el("td", { text: comp.grade_scope_code }),
                  el("td", { text: `${comp.reward_points} نقطة` }),
                  el("td", { text: String(comp.participants_count || 0) }),
                ])
              )
            ),
          ])
        ),
      ])
    );
  }

  // Wire global UI events
  document.getElementById("open-mobile-menu").onclick = () => document.getElementById("sidebar").classList.add("open");
  document.getElementById("close-mobile-menu").onclick = () => document.getElementById("sidebar").classList.remove("open");
  document.getElementById("refresh-current-btn").onclick = () => navigateTo(currentSection);
  document.getElementById("modal-close-btn").onclick = () => document.getElementById("modal-backdrop").classList.add("hidden");
  document.getElementById("logout-btn").onclick = () => {
    authToken = null;
    currentAdmin = null;
    document.getElementById("portal-shell").classList.add("hidden");
    document.getElementById("auth-screen").classList.remove("hidden");
    initAuthScreen();
  };

  initAuthScreen();
})();
