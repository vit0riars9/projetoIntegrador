/* nexPLM - JavaScript único do projeto.
   Todos os dados vêm da API Java (Spring Boot + MySQL/Aurora). As regras de permissão e de fluxo
   são validadas no servidor; as verificações deste arquivo servem apenas para esconder botões,
   mostrar avisos mais cedo e montar as telas. */

/* ---------- cliente da API ---------- */
async function plmApi(method, url, body) {
  const options = { method, headers: {}, credentials: 'same-origin' };
  if (body !== undefined) {
    options.headers['Content-Type'] = 'application/json';
    options.body = JSON.stringify(body);
  }
  let response;
  try {
    response = await fetch(url, options);
  } catch (_) {
    throw new Error('Não foi possível conectar ao servidor. Verifique se a aplicação está em execução.');
  }
  if (response.status === 204) return null;
  let data = null;
  try { data = await response.json(); } catch (_) {}
  if (!response.ok) {
    const error = new Error(data?.message || 'Não foi possível concluir a operação.');
    error.status = response.status;
    throw error;
  }
  return data;
}

/* ---------- tela de login / cadastro / esqueci a senha ---------- */
document.addEventListener('DOMContentLoaded', () => {
  if (!document.querySelector('#authScreen')) return;
  const $ = s => document.querySelector(s);
  const $$ = s => [...document.querySelectorAll(s)];
  function msg(t, type = 'danger') { const e = $('#authMessage'); e.textContent = t; e.className = `alert alert-${type} mt-3`; }
  function clear() { const e = $('#authMessage'); e.textContent = ''; e.className = 'alert d-none mt-3'; }
  function mode(x) {
    clear();
    const l = x === 'login', r = x === 'register';
    $('#loginForm').classList.toggle('d-none', !l);
    $('#registerForm').classList.toggle('d-none', !r);
    $('#forgotForm').classList.toggle('d-none', x !== 'forgot');
    $('#loginTab').classList.toggle('active', l);
    $('#registerTab').classList.toggle('active', r);
  }
  $('#loginTab').onclick = () => mode('login');
  $('#registerTab').onclick = () => mode('register');
  $('#showForgot').onclick = () => { mode('forgot'); $('#forgotEmail').value = $('#loginEmail').value.trim(); };
  $$('[data-show-register]').forEach(b => b.onclick = () => mode('register'));
  $$('[data-show-login]').forEach(b => b.onclick = () => mode('login'));

  $('#registerForm').addEventListener('submit', async e => {
    e.preventDefault(); clear();
    const form = e.target;
    const payload = {
      username: $('#registerUsername').value.trim(),
      name: $('#registerName').value.trim(),
      phone: $('#registerPhone').value.trim(),
      email: $('#registerEmail').value.trim().toLowerCase(),
      department: $('#registerDepartment').value,
      profile: $('#registerProfile').value,
      password: $('#registerPassword').value
    };
    if (payload.password.length < 8) return msg('A senha precisa ter pelo menos 8 caracteres.');
    if (!['P&D', 'Produção', 'Compras', 'Marketing'].includes(payload.department)) return msg('Selecione um departamento válido.');
    if (!['Gerente', 'Colaborador'].includes(payload.profile)) return msg('Selecione o perfil.');
    if (['Compras', 'Marketing'].includes(payload.department) && payload.profile !== 'Gerente') return msg('Nos departamentos de Compras e Marketing, o perfil deve ser Gerente.');
    try {
      await plmApi('POST', '/api/auth/registrar', payload);
      form.reset(); mode('login');
      $('#loginEmail').value = payload.email;
      msg('Conta criada. Entre com seu e-mail e senha.', 'success');
    } catch (err) { msg(err.message); }
  });

  $('#forgotForm').addEventListener('submit', async e => {
    e.preventDefault(); clear();
    const email = $('#forgotEmail').value.trim().toLowerCase(), password = $('#forgotPassword').value;
    if (password.length < 8) return msg('A senha precisa ter pelo menos 8 caracteres.');
    try {
      await plmApi('POST', '/api/auth/redefinir-senha', { email, password });
      e.target.reset(); mode('login');
      $('#loginEmail').value = email;
      msg('Senha atualizada. Entre com sua nova senha.', 'success');
    } catch (err) { msg(err.message); }
  });

  $('#loginForm').addEventListener('submit', async e => {
    e.preventDefault(); clear();
    try {
      await plmApi('POST', '/api/auth/login', { email: $('#loginEmail').value.trim().toLowerCase(), password: $('#loginPassword').value });
      location.href = 'pages/dashboard.html';
    } catch (err) { msg(err.message); }
  });

  // Quem já está logado vai direto para o sistema.
  plmApi('GET', '/api/auth/me').then(() => { location.href = 'pages/dashboard.html'; }).catch(() => {});
});

/* ---------- aplicação (páginas internas) ---------- */
document.addEventListener('DOMContentLoaded', async () => {
  if (!document.querySelector('#appShell')) return;
  const $ = (s, root = document) => root.querySelector(s);
  const $$ = (s, root = document) => [...root.querySelectorAll(s)];
  const modules = ['ideias', 'projetos', 'produtos', 'receitas', 'testes', 'compras', 'marketing', 'aprovacoes', 'liberacoes', 'usuarios', 'lixeira'];
  const labels = { ideias: 'ideia', projetos: 'projeto', produtos: 'produto', receitas: 'receita', testes: 'teste', compras: 'análise de compras', marketing: 'análise de marketing', aprovacoes: 'aprovação', liberacoes: 'liberação final', usuarios: 'usuário', lixeira: 'item excluído' };
  const departments = ['Administrativo', 'P&D', 'Produção', 'Compras', 'Marketing'];
  const exportable = ['ideias', 'projetos', 'produtos', 'receitas', 'testes', 'compras', 'marketing', 'aprovacoes', 'liberacoes'];
  const MAX_FILE_BYTES = 10 * 1024 * 1024;
  const relationKeys = ['ideaId', 'projectId', 'productId', 'recipeId', 'testId', 'purchaseId', 'marketingId'];

  let records = Object.fromEntries(modules.map(m => [m, []]));
  let currentUser = null;
  let editingRecordId = null;
  const activeStatusTab = { ideias: 'pendente', projetos: 'pendente', produtos: 'pendente', receitas: 'pendente', testes: 'pendente' };
  let activeApprovalTab = 'ideias';

  const recordModal = bootstrap.Modal.getOrCreateInstance($('#recordModal'));
  const toast = bootstrap.Toast.getOrCreateInstance($('#appToast'), { delay: 2800 });
  const submitButton = $('#recordModal button[type="submit"]');
  const defaultSubmitText = submitButton ? submitButton.textContent : 'Salvar registro';
  function notify(message) { $('#toastText').textContent = message; toast.show(); }
  function safe(value) { return String(value ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c])); }
  function formatDate(value) { if (!value) return '—'; const d = new Date(`${value}T12:00:00`); return Number.isNaN(d.getTime()) ? value : new Intl.DateTimeFormat('pt-BR').format(d); }
  function goToLogin() { window.location.replace('../index.html'); }

  /* ----- sessão ----- */
  try { currentUser = await plmApi('GET', '/api/auth/me'); } catch (_) { goToLogin(); return; }
  function paintUser() {
    $('#loggedUserName').textContent = currentUser.name;
    $('#loggedUserRole').textContent = `${currentUser.profile} · ${currentUser.department}`;
    $('#userAvatar').textContent = (currentUser.name || 'U').trim().charAt(0).toUpperCase();
    $('#topAvatar').textContent = $('#userAvatar').textContent;
    $('#topUserEmail').textContent = currentUser.email;
  }
  paintUser();
  const currentModule = document.querySelector('.page')?.dataset.module || 'ideias';
  $('#breadcrumbTitle').textContent = document.querySelector('.page')?.dataset.title || 'nexPLM';
  $$('[data-page]').forEach(a => a.classList.toggle('active', a.dataset.page === currentModule));
  $('#logoutButton')?.addEventListener('click', async () => { try { await plmApi('POST', '/api/auth/logout'); } catch (_) {} goToLogin(); });
  $('#topAvatar')?.addEventListener('click', () => { window.location.href = 'perfil.html'; });
  $('#topAvatar')?.setAttribute('title', 'Meu perfil'); $('#topAvatar')?.setAttribute('role', 'button'); $('#topAvatar')?.setAttribute('tabindex', '0');
  $('#mobileMenu').addEventListener('click', () => $('#sidebar').classList.toggle('open'));

  /* ----- dados ----- */
  async function reload() {
    const data = await plmApi('GET', '/api/registros');
    records = Object.fromEntries(modules.map(m => [m, Array.isArray(data[m]) ? data[m] : []]));
    renderAll();
  }
  function fail(err) {
    if (err.status === 401) { goToLogin(); return; }
    notify(err.message);
  }
  /** Executa uma chamada à API, recarrega os dados e avisa o resultado. */
  async function run(action, okMessage) {
    try {
      await action();
      await reload();
      if (okMessage) notify(okMessage);
      return true;
    } catch (err) { fail(err); return false; }
  }

  /* ----- permissões (espelho das regras do servidor, só para a interface) ----- */
  function isAdmin() { return currentUser?.profile === 'ADM geral'; }
  function isManager() { return currentUser?.profile === 'Gerente'; }
  const moduleDepartment = { ideias: 'P&D', projetos: 'P&D', produtos: 'Produção', receitas: 'Produção', testes: 'Produção', compras: 'Compras', marketing: 'Marketing' };
  const operationalModules = ['ideias', 'projetos', 'produtos', 'receitas', 'testes', 'compras', 'marketing'];
  const approvalModules = ['ideias', 'projetos', 'produtos', 'testes'];
  const specialistModules = ['compras', 'marketing'];
  function responsibleDepartment(module) { return moduleDepartment[module] || null; }
  // Cada conta operacional acessa somente as páginas do próprio departamento. Aprovações ficam
  // restritas aos gerentes de P&D e Produção. O ADM geral mantém visão administrativa.
  function canAccessModule(module) {
    if (isAdmin()) return true;
    if (module === 'aprovacoes') return isManager() && ['P&D', 'Produção'].includes(currentUser?.department);
    if (module === 'usuarios' || module === 'lixeira' || module === 'liberacoes') return false;
    return Boolean(moduleDepartment[module] && currentUser?.department === moduleDepartment[module]);
  }
  function canCreateModule(module) {
    if (module === 'liberacoes') return isAdmin();
    if (isAdmin()) return false;
    if (!operationalModules.includes(module) || currentUser?.department !== responsibleDepartment(module)) return false;
    if (module === 'testes') return currentUser?.profile === 'Colaborador';
    if (specialistModules.includes(module)) return isManager();
    return true;
  }
  function isLocked(record) { return ['Aguardando aprovação', 'Aprovado'].includes(record.approvalStatus); }
  // Ideias reprovadas são registros definitivos: não podem ser editadas nem reenviadas.
  function isRejectedIdea(record) { return record?._module === 'ideias' && (record.approvalStatus === 'Reprovado' || ['Recusado', 'Reprovado'].includes(record.status)); }
  function canManageUsers() { return isAdmin(); }
  function sourceRecord(approval) { return records[approval.sourceModule]?.find(r => r.id === approval.sourceId); }
  function canReview(r) {
    const dept = r.sourceModule === 'testes' ? 'Produção' : r.department;
    const src = sourceRecord(r);
    return isManager() && ['P&D', 'Produção'].includes(currentUser?.department) && dept === currentUser.department && src?.createdByEmail !== currentUser.email;
  }
  function allowedApprovalModules() {
    if (isAdmin()) return [...approvalModules];
    if (!isManager()) return [];
    if (currentUser?.department === 'P&D') return ['ideias', 'projetos'];
    if (currentUser?.department === 'Produção') return ['produtos', 'testes'];
    return [];
  }
  function setupApprovalTabs() {
    const allowed = allowedApprovalModules();
    const tabLabels = { ideias: 'Solicitação de ideia', projetos: 'Solicitação de projeto', produtos: 'Solicitação de produto', testes: 'Teste de receita' };
    const root = $('#approvalDepartmentTabs');
    if (!root) return;
    if (!allowed.includes(activeApprovalTab)) activeApprovalTab = allowed[0] || '';
    root.querySelectorAll('[data-approval-tab]').forEach(btn => {
      const module = btn.dataset.approvalTab;
      btn.classList.toggle('d-none', !allowed.includes(module));
      btn.classList.toggle('btn-primary', module === activeApprovalTab && allowed.includes(module));
      btn.classList.toggle('btn-outline-primary', module !== activeApprovalTab || !allowed.includes(module));
      btn.textContent = tabLabels[module];
    });
  }
  function canEditRecord(r) {
    if (isRejectedIdea(r)) return false;
    if (r?._module === 'receitas' && (r.approvalStatus === 'Reprovado' || ['Recusado', 'Reprovado', 'Necessita ajustes'].includes(r.status))) return false;
    if (r?._module === 'testes' && (r.approvalStatus === 'Reprovado' || ['Reprovado', 'Recusado'].includes(r.status))) return false;
    if (isAdmin()) return false;
    if (r.department !== currentUser?.department) return false;
    if (r.approvalStatus === 'Aprovado' || r.status === 'Aprovado') return false;
    if (specialistModules.includes(r._module || '')) return false;
    if (isLocked(r)) return false;
    return r.createdByEmail === currentUser.email || isManager();
  }
  function prerequisites(module) {
    if (module === 'ideias') return true;
    if (module === 'projetos') return records.ideias.some(r => r.approvalStatus === 'Aprovado');
    if (module === 'produtos') return records.projetos.some(r => r.approvalStatus === 'Aprovado');
    if (module === 'receitas') return records.produtos.some(r => r.approvalStatus === 'Aprovado');
    if (module === 'testes') return records.receitas.length > 0;
    if (module === 'compras') return records.testes.some(r => r.status === 'Aprovado' && r.approvalStatus === 'Aprovado');
    if (module === 'marketing') return records.compras.some(r => r.status === 'Concluído');
    if (module === 'liberacoes') return records.marketing.some(r => r.status === 'Concluído') && records.compras.some(r => r.status === 'Concluído') && records.testes.some(r => r.status === 'Aprovado');
    return true;
  }
  function prerequisiteMessage(module) {
    const msg = { projetos: 'É necessário ter uma ideia aprovada.', produtos: 'É necessário ter um projeto aprovado.', receitas: 'É necessário ter um produto aprovado.', testes: 'É necessário ter uma receita cadastrada.', compras: 'É necessário ter um teste de receita aprovado pelo gerente de Produção.', marketing: 'É necessário ter uma análise de Compras concluída.', liberacoes: 'Testes, Compras e Marketing precisam estar concluídos antes da liberação final.' };
    return msg[module] || 'A etapa anterior ainda não foi aprovada.';
  }
  function relationOptions(module) {
    const named = r => ({ value: r.id, label: `${r.name} (${r.code})` });
    const product = r => ({ value: r.id, label: `${r.productName || 'Produto'} - ${r.code}` });
    if (module === 'projetos') return records.ideias.filter(r => r.approvalStatus === 'Aprovado').map(named);
    if (module === 'produtos') return records.projetos.filter(r => r.approvalStatus === 'Aprovado').map(named);
    if (module === 'receitas') return records.produtos.filter(r => r.approvalStatus === 'Aprovado').map(named);
    if (module === 'testes') return records.receitas
      .filter(r => !records.testes.some(t => t.recipeId === r.id) && !(r.productId && records.testes.some(t => t.productId === r.productId && t.status === 'Aprovado')))
      .map(r => ({ value: r.id, label: `${r.productName || 'Receita'} v${r.version || 1} (${r.code})` }));
    if (module === 'compras') return records.testes.filter(r => r.status === 'Aprovado').map(product);
    if (module === 'marketing') return records.compras.filter(r => r.status === 'Concluído').map(product);
    if (module === 'liberacoes') return records.marketing.filter(r => r.status === 'Concluído').map(product);
    return [];
  }

  /* ----- formulários ----- */
  // A versão das receitas é numerada automaticamente pelo servidor (v1, v2, ...).
  const fieldSets = {
    ideias: [['name', 'Título da ideia', 'text', true], ['description', 'Descrição', 'textarea', true]],
    projetos: [['name', 'Nome do projeto', 'text', true], ['description', 'Descrição', 'textarea', true], ['ideaId', 'Ideia relacionada (opcional)', 'relation:projetos', false]],
    produtos: [['name', 'Nome do produto', 'text', true], ['description', 'Descrição', 'textarea', true], ['projectId', 'Projeto relacionado (opcional)', 'relation:produtos', false], ['launchDate', 'Data prevista para lançamento', 'date', true]],
    receitas: [['ingredientsFile', 'Arquivo de ingredientes', 'file', true], ['preparationFile', 'Arquivo do modo de preparo', 'file', true], ['measures', 'Medidas / quantidades', 'textarea', true], ['productId', 'Produto relacionado (opcional)', 'relation:receitas', false], ['observations', 'Observações', 'textarea', false]],
    testes: [['recipeId', 'Receita', 'relation:testes', true], ['observations', 'Descrição do teste / resultado observado', 'textarea', true]],
    compras: [['testId', 'Teste de receita aprovado', 'relation:compras', true], ['suppliers', 'Fornecedores', 'textarea', true], ['materials', 'Insumos / disponibilidade', 'textarea', true], ['costs', 'Custos e viabilidade de aquisição', 'textarea', true]],
    marketing: [['purchaseId', 'Análise de Compras concluída', 'relation:marketing', true], ['commercialName', 'Nome / posicionamento comercial', 'text', true], ['targetAudience', 'Público-alvo', 'textarea', true], ['packaging', 'Embalagem e informações comerciais', 'textarea', true]],
    liberacoes: [['marketingId', 'Produto pronto para liberação', 'relation:liberacoes', true], ['releaseDecision', 'Decisão final', 'selectRelease', true], ['justification', 'Justificativa', 'textarea', true]],
    usuarios: [['username', 'Nome de usuário', 'text', true], ['name', 'Nome completo', 'text', true], ['phone', 'Telefone', 'tel', true], ['email', 'E-mail', 'email', true], ['department', 'Departamento', 'selectDept', true], ['profile', 'Perfil', 'selectProfileAdmin', true], ['newPassword', 'Senha inicial (mínimo 8 caracteres)', 'password', true]]
  };
  function optionList(values, selected, placeholder) { return `<option value="">${placeholder}</option>${values.map(v => `<option value="${safe(v)}" ${v === selected ? 'selected' : ''}>${safe(v)}</option>`).join('')}`; }
  function fieldMarkup([key, label, type, required], module, record = null) {
    const req = required ? 'required' : ''; const id = `field-${key}`; const value = record?.[key] ?? '';
    if (key === 'newPassword' && record) return '';
    if (type === 'textarea') return `<div><label class="form-label" for="${id}">${label}</label><textarea class="form-control" id="${id}" name="${key}" rows="3" ${req}>${safe(value)}</textarea></div>`;
    if (type === 'file') { const existing = record?.[key + 'Name']; return `<div><label class="form-label" for="${id}">${label}</label><input class="form-control" id="${id}" name="${key}" type="file" ${existing ? '' : req}>${existing ? `<div class="form-text">Arquivo atual: ${safe(existing)}</div>` : ''}</div>`; }
    if (type === 'selectRelease') return `<div><label class="form-label" for="${id}">${label}</label><select class="form-select" id="${id}" name="${key}" ${req}>${optionList(['Liberar produto', 'Não liberar'], value, 'Selecione a decisão')}</select></div>`;
    if (type === 'selectDept') return `<div><label class="form-label" for="${id}">${label}</label><select class="form-select" id="${id}" name="${key}" ${req}>${optionList(departments, value, 'Selecione um departamento')}</select></div>`;
    if (type === 'selectProfileAdmin') {
      let profiles = ['Colaborador', 'Gerente', 'ADM geral'];
      if (records.usuarios.some(u => u.profile === 'ADM geral' && u.email !== record?.email)) profiles = profiles.filter(p => p !== 'ADM geral');
      return `<div><label class="form-label" for="${id}">${label}</label><select class="form-select" id="${id}" name="${key}" ${req}>${optionList(profiles, value, 'Selecione um perfil')}</select></div>`;
    }
    if (type.startsWith('relation:')) { const options = relationOptions(type.slice(9)); return `<div><label class="form-label" for="${id}">${label}</label><select class="form-select" id="${id}" name="${key}" ${req}><option value="">Selecione</option>${options.map(o => `<option value="${safe(o.value)}" ${o.value === value ? 'selected' : ''}>${safe(o.label)}</option>`).join('')}</select></div>`; }
    return `<div><label class="form-label" for="${id}">${label}</label><input class="form-control" id="${id}" name="${key}" type="${type}" value="${safe(value)}" ${req}></div>`;
  }
  function syncAdminDepartment(profileSelect, departmentSelect) {
    if (!profileSelect || !departmentSelect) return;
    const profile = profileSelect.value; const current = departmentSelect.value;
    let allowed = [...departments];
    if (profile === 'ADM geral') allowed = ['Administrativo'];
    else if (profile === 'Colaborador') allowed = ['P&D', 'Produção'];
    else if (profile === 'Gerente') allowed = ['P&D', 'Produção', 'Compras', 'Marketing'];
    departmentSelect.innerHTML = optionList(allowed, allowed.includes(current) ? current : '', 'Selecione um departamento');
    if (profile === 'ADM geral') departmentSelect.value = 'Administrativo';
    departmentSelect.disabled = false; // campos disabled não entram no FormData
  }
  function openAdd(module) {
    if (module === 'usuarios' && !canManageUsers()) { notify('Somente o ADM geral pode cadastrar usuários por esta página.'); return; }
    if (['aprovacoes', 'perfis', 'departamentos'].includes(module)) { notify('Este módulo é gerenciado pelo fluxo do sistema.'); return; }
    if (module !== 'usuarios' && !canCreateModule(module)) { notify(`Esta etapa é responsabilidade do departamento ${responsibleDepartment(module) || 'dos gerentes envolvidos / ADM'}.`); return; }
    if (!prerequisites(module)) { notify(prerequisiteMessage(module)); return; }
    editingRecordId = null;
    if (submitButton) submitButton.textContent = defaultSubmitText;
    $('#recordForm').dataset.module = module; $('#recordForm').dataset.mode = 'add';
    $('#recordModalTitle').textContent = `Adicionar ${labels[module]}`;
    $('#recordModalSubtitle').textContent = `Preencha as informações de ${labels[module]}.`;
    const fields = fieldSets[module] || [];
    $('#recordFields').innerHTML = `<div class="field-stack">${fields.map(f => fieldMarkup(f, module)).join('')}${module === 'testes' ? '<p class="form-text mb-0">O produto e a versão serão preenchidos a partir da receita selecionada.</p>' : ''}${module === 'receitas' ? '<p class="form-text mb-0">A versão da receita é numerada automaticamente. Arquivos de até 10 MB.</p>' : ''}<p class="form-text mb-0">Responsável, departamento, perfil e data de criação serão registrados automaticamente com base na sua conta.</p></div>`;
    if (module === 'usuarios') { const p = $('#field-profile'), d = $('#field-department'); syncAdminDepartment(p, d); p?.addEventListener('change', () => syncAdminDepartment(p, d)); }
    recordModal.show();
  }
  function openEdit(module, id) {
    const record = records[module].find(r => r.id === id); if (!record) return;
    if (submitButton) submitButton.textContent = defaultSubmitText;
    if (module === 'usuarios') {
      if (!canManageUsers()) { notify('Somente o ADM geral pode alterar perfil ou departamento de usuários.'); return; }
      editingRecordId = id; $('#recordForm').dataset.module = 'usuarios'; $('#recordForm').dataset.mode = 'edit';
      $('#recordModalTitle').textContent = 'Gerenciar funcionário'; $('#recordModalSubtitle').textContent = 'Confirme o e-mail do funcionário. Somente departamento e perfil podem ser alterados.';
      $('#recordFields').innerHTML = `<div class="field-stack"><div><label class="form-label" for="field-email">E-mail do funcionário</label><input class="form-control" id="field-email" name="email" type="email" value="${safe(record.email)}" required></div><div><label class="form-label" for="field-department">Departamento</label><select class="form-select" id="field-department" name="department" required>${optionList(['P&D', 'Produção', 'Compras', 'Marketing'], record.department, 'Selecione')}</select></div><div><label class="form-label" for="field-profile">Perfil</label><select class="form-select" id="field-profile" name="profile" required>${optionList(['Colaborador', 'Gerente'], record.profile, 'Selecione')}</select></div></div>`;
      if (submitButton) submitButton.textContent = 'Salvar alterações';
      recordModal.show(); return;
    }
    if (module === 'aprovacoes') {
      if (!canReview(record)) { notify('Você não tem permissão para decidir esta aprovação.'); return; }
      if (record.status !== 'Aguardando aprovação') { notify('Esta solicitação já foi decidida.'); return; }
      const source = sourceRecord(record);
      if (source?.createdByEmail === currentUser.email) { notify('Você não pode aprovar um item criado por você. A solicitação deve ser encaminhada ao ADM geral.'); return; }
      editingRecordId = id; $('#recordForm').dataset.module = module; $('#recordForm').dataset.mode = 'edit';
      $('#recordModalTitle').textContent = 'Analisar solicitação'; $('#recordModalSubtitle').textContent = `${record.item} · ${record.code}`;
      $('#recordFields').innerHTML = `<div class="field-stack"><div><label class="form-label">Etapa</label><input class="form-control" value="${safe(record.stageLabel || record.type)}" disabled></div><div><label class="form-label">Produto / ideia</label><input class="form-control" value="${safe(record.productLabel || record.item)}" disabled></div><div><label class="form-label">ID do item</label><input class="form-control" value="${safe(record.sourceCode || record.sourceId)}" disabled></div><div><label class="form-label">Detalhes para análise</label><textarea class="form-control" rows="4" disabled>${safe(record.details || '—')}</textarea></div><div><label class="form-label">Nº solicitação</label><input class="form-control" value="${safe(record.requestNo)}" disabled></div><div><label class="form-label">Departamento</label><input class="form-control" value="${safe(record.department)}" disabled></div><div><label class="form-label" for="field-status">Decisão</label><select class="form-select" id="field-status" name="status" required><option>Aguardando aprovação</option><option>Aprovado</option><option>Reprovado</option></select></div><div><label class="form-label" for="field-rejectionReason">Justificativa / o que não deu certo</label><textarea class="form-control" id="field-rejectionReason" name="rejectionReason" rows="3" placeholder="Descreva o motivo da reprovação"></textarea></div></div>`;
      recordModal.show(); return;
    }
    if (module === 'liberacoes') {
      if (!isAdmin()) { notify('Somente o ADM pode alterar a liberação final.'); return; }
      if (record.releaseDecision === 'Liberar produto' || record.status === 'Liberar produto') { notify('A decisão de liberação já foi concluída e não pode ser alterada.'); return; }
    } else {
      record._module = module;
      if (!canEditRecord(record)) { notify('Você não tem permissão para editar este registro.'); return; }
    }
    editingRecordId = id; $('#recordForm').dataset.module = module; $('#recordForm').dataset.mode = 'edit';
    $('#recordModalTitle').textContent = `Editar ${labels[module]}`;
    $('#recordModalSubtitle').textContent = 'Atualize os dados permitidos para este registro.';
    // Relacionamentos já definidos não mudam na edição; isso preserva o histórico do fluxo.
    const fields = (fieldSets[module] || []).filter(f => f[0] !== 'newPassword' && !relationKeys.includes(f[0]));
    let html = fields.map(f => fieldMarkup(f, module, record)).join('');
    if (module === 'receitas' && (record.rejectionReason || record.feedback)) html += `<div class="alert alert-warning mb-2"><b>Motivo da reprovação do teste anterior:</b><br>${safe(record.rejectionReason || record.feedback)}</div>`;
    if (approvalModules.includes(module)) html += `<div><label class="form-label">Status</label><input class="form-control" value="${safe(record.status || 'Em andamento')}" disabled></div><div><label class="form-label">Aprovação</label><input class="form-control" value="${safe(record.approvalStatus || 'Pendente')}" disabled></div>`;
    $('#recordFields').innerHTML = `<div class="field-stack">${html}</div>`;
    recordModal.show();
  }
  $$('[data-add]').forEach(button => button.addEventListener('click', () => openAdd(button.dataset.add)));

  async function saveRecordForm(e) {
    e.preventDefault();
    const form = e.currentTarget, module = form.dataset.module, mode = form.dataset.mode, fd = new FormData(form);
    const data = Object.fromEntries(fd.entries());
    Object.keys(data).forEach(k => { if (typeof data[k] === 'string') data[k] = data[k].trim(); });
    async function captureFile(key) {
      const file = fd.get(key);
      if (file instanceof File && file.size) {
        if (file.size > MAX_FILE_BYTES) throw new Error('O arquivo excede o limite de 10 MB.');
        data[key + 'Data'] = await new Promise((resolve, reject) => { const reader = new FileReader(); reader.onload = () => resolve(reader.result); reader.onerror = reject; reader.readAsDataURL(file); });
        data[key + 'Name'] = file.name;
      }
      delete data[key];
    }
    try {
      if (module === 'receitas') { await captureFile('ingredientsFile'); await captureFile('preparationFile'); }
    } catch (err) { notify(err.message); return; }
    if (module === 'usuarios') {
      if (data.profile === 'ADM geral') data.department = 'Administrativo';
      if (data.profile !== 'ADM geral' && data.department === 'Administrativo') { notify('Selecione um departamento válido para este perfil.'); return; }
      if (['Compras', 'Marketing'].includes(data.department) && data.profile !== 'Gerente') { notify('Compras e Marketing permitem somente Gerente.'); return; }
    }

    if (mode === 'edit' && module === 'aprovacoes') {
      if (!['Aprovado', 'Reprovado'].includes(data.status)) { recordModal.hide(); return; }
      const ok = await run(() => plmApi('POST', `/api/aprovacoes/${editingRecordId}/decisao`, { status: data.status, rejectionReason: data.rejectionReason || '' }), `Solicitação ${data.status === 'Aprovado' ? 'aprovada' : 'reprovada'}.`);
      if (ok) recordModal.hide();
      return;
    }
    const isEdit = mode === 'edit';
    const request = () => isEdit ? plmApi('PUT', `/api/registros/${module}/${editingRecordId}`, data) : plmApi('POST', `/api/registros/${module}`, data);
    const okMessage = module === 'usuarios'
      ? (isEdit ? 'Departamento e perfil atualizados.' : 'Usuário cadastrado e exibido na lista.')
      : (isEdit ? 'Registro atualizado.' : `${labels[module][0].toUpperCase() + labels[module].slice(1)} salvo em elaboração.`);
    const ok = await run(request, okMessage);
    if (ok) { recordModal.hide(); form.reset(); }
  }
  $('#recordForm').addEventListener('submit', saveRecordForm);

  /* ----- ações das tabelas ----- */
  function canDeleteRecord(module, r) {
    // Usuários: o ADM pode desligar qualquer conta, exceto a própria e a do ADM geral.
    if (module === 'usuarios') return isAdmin() && r.profile !== 'ADM geral' && String(r.email || '').toLowerCase() !== String(currentUser?.email || '').toLowerCase();
    const rejected = ['Reprovado', 'Recusado'].includes(r.status) || r.approvalStatus === 'Reprovado' || r.status === 'Necessita ajustes';
    return isAdmin() && ['ideias', 'projetos', 'produtos', 'receitas', 'testes'].includes(module) && rejected;
  }
  function deleteButton(module, r) {
    const label = module === 'usuarios' ? 'Desligar' : 'Excluir';
    const title = module === 'usuarios' ? 'Desligar funcionário' : 'Mover para a lixeira';
    return canDeleteRecord(module, r) ? `<button class="btn btn-sm btn-outline-danger ms-1" data-delete="${module}" data-id="${safe(r.id)}" title="${title}" aria-label="${label}"><i class="bi bi-trash3"></i> ${label}</button>` : '';
  }
  function deleteRecord(module, id) {
    const r = records[module]?.find(x => x.id === id);
    if (!r || !canDeleteRecord(module, r)) { notify('Somente o administrador pode excluir registros.'); return; }
    if (!confirm(module === 'usuarios' ? `Desligar ${r.name || r.email}? A pessoa perderá o acesso ao sistema.` : `Mover este ${labels[module]} para a lixeira?`)) return;
    run(() => plmApi('DELETE', `/api/registros/${module}/${id}`), module === 'usuarios' ? 'Funcionário desligado. O acesso foi encerrado.' : 'Item movido para a lixeira.');
  }
  function restoreTrash(id) { if (isAdmin()) run(() => plmApi('POST', `/api/lixeira/${encodeURIComponent(id)}/restaurar`), 'Item restaurado com sucesso.'); }
  function emptyTrash() {
    if (!isAdmin()) { notify('Somente o administrador pode esvaziar a lixeira.'); return; }
    if (!records.lixeira.length) { notify('A lixeira já está vazia.'); return; }
    if (!confirm('Esvaziar a lixeira? Esta ação excluirá permanentemente todos os itens e não poderá ser desfeita.')) return;
    run(() => plmApi('DELETE', '/api/lixeira'), 'Lixeira esvaziada com sucesso.');
  }
  function submitForApproval(module, id) { run(() => plmApi('POST', `/api/registros/${module}/${id}/enviar-aprovacao`), 'Etapa concluída e enviada ao gerente do departamento para aprovação.'); }
  function createNewRecipeVersion(id) { run(() => plmApi('POST', `/api/registros/receitas/${id}/nova-versao`), 'Nova versão criada. Edite a receita e depois crie um novo teste.'); }
  function rejectedTestForRecipe(recipe) {
    return records.testes.find(t => t.recipeId === recipe.id && (['Recusado', 'Reprovado'].includes(t.status) || t.approvalStatus === 'Reprovado'));
  }

  function actionButtons(module, r) {
    if (module === 'lixeira') return isAdmin() ? `<button class="btn btn-sm btn-outline-dark" data-restore="${safe(r.id)}">↩ Restaurar</button>` : '';
    if (module === 'aprovacoes') {
      const analyze = canReview(r) && r.status === 'Aguardando aprovação' ? `<button class="btn btn-sm btn-outline-dark" data-edit="aprovacoes" data-id="${safe(r.id)}"><i class="bi bi-search"></i> Analisar</button>` : '';
      return analyze || '<span class="text-secondary">—</span>';
    }
    if (module === 'liberacoes') return isAdmin() && r.releaseDecision !== 'Liberar produto' && r.status !== 'Liberar produto' ? `<button class="btn btn-sm btn-outline-dark" data-edit="liberacoes" data-id="${safe(r.id)}"><i class="bi bi-pencil-square"></i> Editar decisão</button>` : '<span class="text-secondary">' + (r.releaseDecision === 'Liberar produto' || r.status === 'Liberar produto' ? 'Decisão final bloqueada' : 'Somente visualização') + '</span>';
    if (module === 'usuarios') return isAdmin() ? `<button class="btn btn-sm btn-outline-dark" data-edit="usuarios" data-id="${safe(r.id)}"><i class="bi bi-gear"></i> Gerenciar</button>${deleteButton(module, r)}` : '<span class="text-secondary">Somente ADM</span>';
    if (operationalModules.includes(module)) {
      r._module = module;
      const edit = canEditRecord(r) ? `<button class="btn btn-sm btn-outline-dark me-1" data-edit="${module}" data-id="${safe(r.id)}"><i class="bi bi-pencil-square"></i> Editar</button>` : '';
      const submit = approvalModules.includes(module) && (module !== 'testes' || r.status !== 'Recusado') && !isRejectedIdea(r) && !isManager() && !isAdmin() && !isLocked(r) && r.department === currentUser?.department && r.createdByEmail === currentUser.email ? `<button class="btn btn-sm btn-primary" data-submit-approval="${module}" data-id="${safe(r.id)}"><i class="bi bi-send"></i> Enviar p/ aprovação</button>` : '';
      const files = module === 'receitas' ? `${r.ingredientsFileUrl ? `<a class="btn btn-sm btn-outline-secondary ms-1" href="${safe(r.ingredientsFileUrl)}" download>Ingredientes</a>` : ''}${r.preparationFileUrl ? `<a class="btn btn-sm btn-outline-secondary ms-1" href="${safe(r.preparationFileUrl)}" download>Preparo</a>` : ''}` : '';
      const recipeRejectedTest = module === 'receitas' ? rejectedTestForRecipe(r) : null;
      const family = module === 'receitas' ? records.receitas.filter(x => x.productId === r.productId) : [];
      const newestRecipeVersion = module === 'receitas' && Number(r.version || 1) === Math.max(0, ...family.map(x => Number(x.version) || 1));
      const hasApprovedProductTest = module === 'receitas' && !!r.productId && records.testes.some(t => t.productId === r.productId && t.status === 'Aprovado' && t.approvalStatus === 'Aprovado');
      const newVersion = (module === 'receitas' && newestRecipeVersion && (r.status === 'Necessita ajustes' || !!recipeRejectedTest) && !hasApprovedProductTest && !family.some(x => x.versionLocked === 'true') && currentUser?.department === 'Produção' && !isAdmin()) ? `<button class="btn btn-sm btn-outline-primary ms-1" data-new-version="${safe(r.id)}"><i class="bi bi-plus-circle"></i> Nova versão</button>` : '';
      return edit + submit + newVersion + files + deleteButton(module, r) || '<span class="text-secondary">Bloqueado</span>';
    }
    return '<span class="text-secondary">—</span>';
  }

  /* ----- tabelas ----- */
  function rowFor(module, r) {
    if (module === 'lixeira') { const x = r.record || {}; const processo = labels[r.originalModule] || r.originalModule; const ident = x.name || x.productName || x.recipeName || x.commercialName || x.email || 'Registro'; return [x.code || '—', ident, processo, formatDate(r.deletedAt), r.deletedBy || 'Administrador']; }
    if (module === 'usuarios') return [r.name, r.email, r.phone, r.profile, r.department];
    return [];
  }
  // Preenche as colunas pelo NOME do cabeçalho do HTML (não pela posição). Assim, remover ou
  // reordenar colunas na página não desloca os valores da tabela.
  function columnValues(module, r) {
    const st = r.status, ap = r.approvalStatus || 'Pendente', dt = formatDate(r.date);
    const common = { 'CÓDIGO': r.code, 'RESPONSÁVEL': r.responsible, 'DEPARTAMENTO': r.department, 'PERFIL': r.profile, 'STATUS': st, 'APROVAÇÃO': ap, 'DATA': dt, 'DATA DE CRIAÇÃO': dt };
    const reason = r.rejectionReason || r.feedback;
    const maps = {
      ideias: { ...common, 'IDEIA': r.name, 'DESCRIÇÃO': r.description },
      projetos: { ...common, 'IDIDEIA': r.ideaCode || '—', 'PROJETO': r.name, 'DESCRIÇÃO': r.description },
      produtos: { ...common, 'PRODUTO': r.name, 'DESCRIÇÃO': r.description, 'IDPROJETO': r.projectCode || '—', 'PROJETO RELACIONADO': r.projectName, 'DATA DE LANÇAMENTO': formatDate(r.releaseDate || r.launchDate) },
      receitas: { ...common, 'IDPRODUTO': r.productCode || '—', 'PRODUTO': r.productName, 'INGREDIENTES': r.ingredientsFileName, 'MODO DE PREPARO': r.preparationFileName, 'MEDIDAS': r.measures, 'OBSERVAÇÃO': (r.observations || '') + (reason ? ` | Motivo da reprovação: ${reason}` : ''), 'VERSÃO': `v${r.version || 1}` },
      testes: { ...common, 'IDRECEITA': r.recipeCode || '—', 'RECEITA': r.recipeName, 'PRODUTO': r.productName, 'VERSÃO': `v${r.version || 1}`, 'RESULTADO': st, 'OBSERVAÇÕES': r.observations, 'DATA DO TESTE': dt },
      compras: { ...common, 'PRODUTO': r.productName, 'FORNECEDORES': r.suppliers, 'INSUMOS': r.materials, 'CUSTOS': r.costs },
      marketing: { ...common, 'PRODUTO': r.productName, 'POSICIONAMENTO': r.commercialName, 'PÚBLICO-ALVO': r.targetAudience, 'EMBALAGEM': r.packaging },
      liberacoes: { ...common, 'PRODUTO': r.productName, 'RECEITA/VERSÃO': r.recipeLabel || '—', 'QUALIDADE': r.quality || 'Aprovado', 'COMPRAS': r.purchases || 'Concluído', 'MARKETING': r.marketing || 'Concluído', 'DECISÃO': r.releaseDecision || st, 'JUSTIFICATIVA': r.justification },
      aprovacoes: { 'SOLICITAÇÃO': r.requestNo, 'ETAPA': r.stageLabel || r.type, 'DEPARTAMENTO': r.department, 'CÓDIGO': r.sourceCode || r.sourceId, 'PRODUTO / IDEIA': r.productLabel || r.item, 'DETALHES': r.details, 'DATA': formatDate(r.date), 'STATUS': st }
    };
    return maps[module] || null;
  }
  function valuesFor(module, r) {
    const map = columnValues(module, r);
    const ths = $$(`#page-${module} thead th`).slice(0, -1).map(th => th.textContent.trim().toLocaleUpperCase('pt-BR'));
    if (map && ths.length && ths.every(h => h in map)) return ths.map(h => map[h]);
    return rowFor(module, r); // páginas sem mapa (usuários, lixeira) ou cabeçalho desconhecido
  }
  function renderAccessRestriction(module, restricted) {
    const page = $(`#page-${module}`);
    if (!page) return;
    const heading = page.querySelector('.page-heading');
    if (!heading) return;
    const headingInfo = heading.querySelector(':scope > div');
    const description = headingInfo?.querySelector('.description');
    if (!headingInfo || !description) return;
    let notice = page.querySelector(':scope > .page-access-restriction');
    if (restricted) {
      // Esconde todo o conteúdo da página, mantendo somente título e subtítulo.
      [...page.children].forEach(child => { if (child !== heading) child.classList.add('d-none'); });
      heading.querySelectorAll(':scope > .add-button, :scope > button, :scope > .heading-actions').forEach(el => el.classList.add('d-none'));
      if (!notice) {
        notice = document.createElement('div');
        notice.className = 'page-access-restriction';
        notice.setAttribute('role', 'alert');
        notice.innerHTML = '<div class="page-access-title">Acesso restrito ao seu departamento</div><p>Você não tem permissão para visualizar as informações desta página.</p>';
        heading.insertAdjacentElement('afterend', notice);
      }
    } else {
      [...page.children].forEach(child => { if (!child.classList.contains('page-access-restriction')) child.classList.remove('d-none'); });
      notice?.remove();
    }
  }
  function statusOf(module, r) {
    if (module === 'receitas') {
      const test = records.testes.find(t => t.recipeId === r.id);
      if (test && (test.approvalStatus === 'Aprovado' || test.status === 'Aprovado')) return 'aprovado';
      if (test && (test.approvalStatus === 'Reprovado' || ['Reprovado', 'Recusado'].includes(test.status))) return 'reprovado';
      return 'pendente';
    }
    if (r.approvalStatus === 'Reprovado' || ['Reprovado', 'Recusado', 'Necessita ajustes'].includes(r.status)) return 'reprovado';
    if (r.approvalStatus === 'Aprovado' || ['Aprovado', 'Aprovada'].includes(r.status)) return 'aprovado';
    return 'pendente';
  }
  function renderModule(module) {
    const page = $(`#page-${module}`);
    if (!page) return;
    const restricted = !canAccessModule(module);
    renderAccessRestriction(module, restricted);
    const tbody = $(`#tbody-${module}`);
    if (restricted || !tbody) return;
    tbody.innerHTML = '';
    let list = records[module];
    // Além de limitar a página, limita também os registros exibidos ao departamento.
    if (!isAdmin() && moduleDepartment[module]) list = list.filter(r => r.department === currentUser?.department);
    if (module === 'aprovacoes') {
      const allowed = allowedApprovalModules();
      setupApprovalTabs();
      list = list.filter(r => allowed.includes(r.sourceModule));
      if (!isAdmin()) list = list.filter(r => (r.sourceModule === 'testes' ? 'Produção' : r.department) === currentUser?.department);
      list = list.filter(r => r.sourceModule === activeApprovalTab);
    }
    if (module === 'lixeira') list = list.filter(r => ['ideias', 'projetos', 'produtos', 'receitas', 'testes'].includes(r.originalModule));
    if (module === 'usuarios' && !isAdmin()) list = [];
    if (['ideias', 'projetos', 'produtos', 'receitas', 'testes'].includes(module)) {
      const counts = { pendente: 0, aprovado: 0, reprovado: 0 };
      list.forEach(r => counts[statusOf(module, r)]++);
      const tabRoot = $(`[data-status-tab="${module}"]`)?.parentElement;
      if (tabRoot) {
        Object.entries(counts).forEach(([key, value]) => { const count = tabRoot.querySelector(`[data-status-count="${key}"]`); if (count) count.textContent = value; });
        tabRoot.querySelectorAll('[data-status-tab]').forEach(btn => btn.classList.toggle('active', btn.dataset.status === activeStatusTab[module]));
      }
      list = list.filter(r => statusOf(module, r) === activeStatusTab[module]);
    }
    if (!list.length) {
      const tr = document.createElement('tr'); tr.className = 'empty-row';
      const message = module === 'aprovacoes' ? (allowedApprovalModules().length ? 'Nenhuma solicitação nesta aba' : 'Acesso restrito aos gerentes dos departamentos de P&D e Produção.') : 'Nenhum registro nesta aba';
      tr.innerHTML = `<td colspan="${$(`#page-${module} thead tr`).children.length}"><div class="empty-state-icon"><i class="bi bi-inbox"></i></div><div class="empty-state-title">${message}</div><div class="empty-state-hint">${module === 'aprovacoes' ? 'As solicitações aparecerão aqui quando forem enviadas para aprovação.' : 'Os registros correspondentes à situação selecionada aparecerão aqui.'}</div></td>`;
      tbody.appendChild(tr); return;
    }
    list.forEach(r => {
      const tr = document.createElement('tr');
      tr.innerHTML = valuesFor(module, r).map(v => `<td>${safe(v || '—')}</td>`).join('') + `<td>${actionButtons(module, r)}</td>`;
      tbody.appendChild(tr);
    });
  }
  function applyPermissions() {
    // Mantém todas as páginas visíveis na lateral. A autorização é aplicada dentro da página:
    // usuários sem permissão veem um aviso e nunca os dados.
    $$('[data-page]').forEach(a => {
      const module = a.dataset.page;
      const allowed = ['dashboard', 'perfil'].includes(module) || canAccessModule(module);
      a.classList.toggle('nav-no-permission', !allowed);
      a.removeAttribute('aria-hidden');
      a.removeAttribute('tabindex');
      a.title = allowed ? '' : 'Você não tem permissão para visualizar os dados desta página.';
    });
    $$('[data-add="usuarios"]').forEach(b => b.classList.add('d-none'));
    $$('[data-add="aprovacoes"]').forEach(b => b.classList.add('d-none'));
    $$('[data-add="liberacoes"]').forEach(b => b.classList.toggle('d-none', !isAdmin()));
    $$('[data-add]').forEach(b => { const m = b.dataset.add; if (operationalModules.includes(m)) { b.classList.toggle('d-none', !canCreateModule(m)); b.disabled = !prerequisites(m); b.title = b.disabled ? prerequisiteMessage(m) : ''; } });
  }
  function renderAll() { applyPermissions(); modules.forEach(renderModule); }

  document.addEventListener('click', e => {
    const approvalTab = e.target.closest('[data-approval-tab]');
    if (approvalTab) {
      const module = approvalTab.dataset.approvalTab;
      if (allowedApprovalModules().includes(module)) { activeApprovalTab = module; renderModule('aprovacoes'); const search = $('[data-search="aprovacoes"]'); if (search) search.value = ''; }
      return;
    }
    const tab = e.target.closest('[data-status-tab]');
    if (tab) { const module = tab.dataset.statusTab; activeStatusTab[module] = tab.dataset.status; renderModule(module); return; }
    const b = e.target.closest('[data-edit]'); if (b) openEdit(b.dataset.edit, b.dataset.id);
    const sbtn = e.target.closest('[data-submit-approval]'); if (sbtn) submitForApproval(sbtn.dataset.submitApproval, sbtn.dataset.id);
    const dbtn = e.target.closest('[data-delete]'); if (dbtn) deleteRecord(dbtn.dataset.delete, dbtn.dataset.id);
    const rb = e.target.closest('[data-restore]'); if (rb) restoreTrash(rb.dataset.restore);
    const eb = e.target.closest('[data-empty-trash]'); if (eb) emptyTrash();
    const nv = e.target.closest('[data-new-version]'); if (nv) createNewRecipeVersion(nv.dataset.newVersion);
  });
  $$('[data-search]').forEach(input => input.addEventListener('input', () => {
    const module = input.dataset.search, query = input.value.toLocaleLowerCase('pt-BR');
    const tbody = $(`#tbody-${module}`); if (!tbody) return;
    $$('tr', tbody).forEach(tr => { if (tr.classList.contains('empty-row')) return; tr.hidden = !tr.textContent.toLocaleLowerCase('pt-BR').includes(query); });
  }));

  /* ----- exportação de relatórios (CSV) ----- */
  function addExportButton() {
    if (!exportable.includes(currentModule) || !canAccessModule(currentModule)) return;
    const heading = $('.page-heading'); if (!heading) return;
    const actions = document.createElement('div'); actions.className = 'heading-actions';
    [...heading.children].filter(el => el.matches('button, a')).forEach(el => actions.appendChild(el));
    const link = document.createElement('a');
    link.className = 'btn btn-outline-secondary'; link.href = `/api/relatorios/${currentModule}`; link.download = '';
    link.innerHTML = '<i class="bi bi-download"></i> Exportar CSV';
    actions.appendChild(link); heading.appendChild(actions);
  }

  /* ----- dashboard ----- */
  async function renderDashboard() {
    const set = (id, text) => { const el = $(`#${id}`); if (el) el.textContent = text; };
    const num = v => (v === null || v === undefined) ? '—' : String(v);
    try {
      const d = await plmApi('GET', '/api/dashboard');
      set('kpiProjetos', num(d.projetos.emAndamento));
      set('kpiProjetosSub', `${d.projetos.total} no total · ${d.projetos.aprovados} aprovados`);
      set('kpiPendentes', num(d.aprovacoes.pendentes));
      set('kpiPendentesSub', `${d.aprovacoes.aprovadas} aprovadas · ${d.aprovacoes.reprovadas} reprovadas` + (d.aprovacoes.tempoMedioDias != null ? ` · ${d.aprovacoes.tempoMedioDias} dia(s) em média` : ''));
      set('kpiMercado', num(d.analiseMercado.concluidas));
      set('kpiMercadoSub', `${d.analiseMercado.compras} de compras · ${d.analiseMercado.marketing} de marketing`);
      set('kpiTestes', num(d.testes.aprovados));
      set('kpiTestesSub', `${d.testes.total} testes · ${d.testes.reprovados} reprovados`);
      set('kpiLiberados', num(d.lancamento.liberados));
      set('kpiLiberadosSub', `${d.lancamento.naoLiberados} não liberados`);
      set('kpiTtm', d.lancamento.timeToMarketDias != null ? `${d.lancamento.timeToMarketDias} dias` : '—');
      const max = Math.max(1, ...d.funil.map(f => f.quantidade));
      $('#funnel').innerHTML = d.funil.map(f => `<div class="funnel-row ${['LANCADO', 'DESCARTADO'].includes(f.etapa) ? 'is-final' : ''}"><span>${safe(f.rotulo)}</span><div class="funnel-track"><div class="funnel-bar" style="width:${Math.round(f.quantidade * 100 / max)}%"></div></div><span class="funnel-count">${f.quantidade}</span></div>`).join('');
      set('dashUpdated', `Atualizado às ${new Date().toLocaleTimeString('pt-BR')}.`);
    } catch (err) { if (err.status === 401) goToLogin(); else set('dashUpdated', err.message); }
  }

  /* ----- meu perfil ----- */
  if ($('#profileForm')) {
    $('#profileUsername').value = currentUser.username || '';
    $('#profileName').value = currentUser.name || '';
    $('#profilePhone').value = currentUser.phone || '';
    $('#profileEmail').value = currentUser.email || '';
    $('#profileForm').addEventListener('submit', async e => {
      e.preventDefault();
      const payload = {
        username: $('#profileUsername').value.trim(), name: $('#profileName').value.trim(), phone: $('#profilePhone').value.trim(),
        email: $('#profileEmail').value.trim().toLowerCase(), password: $('#profilePassword').value
      };
      if (!payload.username || !payload.name || !payload.email) { notify('Preencha nome de usuário, nome completo e e-mail.'); return; }
      if (payload.password && payload.password.length < 8) { notify('A nova senha precisa ter pelo menos 8 caracteres.'); return; }
      try {
        currentUser = await plmApi('PUT', '/api/auth/perfil', payload);
        $('#profilePassword').value = '';
        paintUser();
        notify('Dados do perfil atualizados com sucesso.');
      } catch (err) { fail(err); }
    });
  }

  /* ----- inicialização ----- */
  addExportButton();
  try { await reload(); } catch (err) { fail(err); }
  if ($('#dashboardRoot')) { renderDashboard(); setInterval(renderDashboard, 30000); }
});
