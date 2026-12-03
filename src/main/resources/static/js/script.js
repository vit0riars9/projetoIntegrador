/* PLM - JavaScript único do projeto.
   Todos os dados vêm da API Java (Spring Boot + MySQL). As regras de permissão e de fluxo são
   validadas no servidor; as verificações deste arquivo servem apenas para esconder botões e
   mostrar mensagens mais cedo. */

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

/* ---------- tela de login / cadastro ---------- */
document.addEventListener('DOMContentLoaded', () => {
  if (!document.querySelector('#authScreen')) return;
  const $ = s => document.querySelector(s);
  const $$ = s => [...document.querySelectorAll(s)];
  function msg(t, type = 'danger') { const e = $('#authMessage'); e.textContent = t; e.className = `alert alert-${type} mt-3`; }
  function clear() { const e = $('#authMessage'); e.textContent = ''; e.className = 'alert d-none mt-3'; }
  function mode(x) {
    clear();
    const l = x === 'login';
    $('#loginForm').classList.toggle('d-none', !l);
    $('#registerForm').classList.toggle('d-none', l);
    $('#loginTab').classList.toggle('active', l);
    $('#registerTab').classList.toggle('active', !l);
  }
  $('#loginTab').onclick = () => mode('login');
  $('#registerTab').onclick = () => mode('register');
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
      password: $('#registerPassword').value
    };
    if (payload.password.length < 8) return msg('A senha precisa ter pelo menos 8 caracteres.');
    try {
      await plmApi('POST', '/api/auth/registrar', payload);
      form.reset(); mode('login');
      $('#loginEmail').value = payload.email;
      msg('Conta criada. Entre com seu e-mail e senha.', 'success');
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
  const departments = ['Administrativo', 'Qualidade', 'Produção', 'Marketing', 'Compras', 'P&D'];
  const exportable = ['ideias', 'projetos', 'produtos', 'receitas', 'testes', 'compras', 'marketing', 'aprovacoes', 'liberacoes'];
  const MAX_FILE_BYTES = 10 * 1024 * 1024;

  let records = Object.fromEntries(modules.map(m => [m, []]));
  let currentUser = null;
  let editingRecordId = null;

  const recordModal = bootstrap.Modal.getOrCreateInstance($('#recordModal'));
  const toast = bootstrap.Toast.getOrCreateInstance($('#appToast'), { delay: 2800 });
  function notify(message) { $('#toastText').textContent = message; toast.show(); }
  function safe(value) { return String(value ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c])); }
  function formatDate(value) { if (!value) return '—'; const d = new Date(`${value}T12:00:00`); return Number.isNaN(d.getTime()) ? value : new Intl.DateTimeFormat('pt-BR').format(d); }
  function goToLogin() { window.location.replace('../index.html'); }

  /* ----- sessão e dados ----- */
  try { currentUser = await plmApi('GET', '/api/auth/me'); } catch (_) { goToLogin(); return; }
  $('#loggedUserName').textContent = currentUser.name;
  $('#loggedUserRole').textContent = `${currentUser.profile} · ${currentUser.department}`;
  $('#userAvatar').textContent = (currentUser.name || 'U').trim().charAt(0).toUpperCase();
  $('#topAvatar').textContent = $('#userAvatar').textContent;
  $('#topUserEmail').textContent = currentUser.email;
  const currentModule = document.querySelector('.page')?.dataset.module || 'ideias';
  $('#breadcrumbTitle').textContent = document.querySelector('.page')?.dataset.title || 'PLM';
  $$('[data-page]').forEach(a => a.classList.toggle('active', a.dataset.page === currentModule));
  $('#logoutButton').addEventListener('click', async () => { try { await plmApi('POST', '/api/auth/logout'); } catch (_) {} goToLogin(); });
  $('#mobileMenu').addEventListener('click', () => $('#sidebar').classList.toggle('open'));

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
  const moduleDepartment = { ideias: 'P&D', projetos: 'P&D', produtos: 'Produção', receitas: 'Produção', testes: 'Qualidade', compras: 'Compras', marketing: 'Marketing' };
  const operationalModules = ['ideias', 'projetos', 'produtos', 'receitas', 'testes', 'compras', 'marketing'];
  const approvalModules = ['ideias', 'projetos', 'produtos', 'receitas', 'testes'];
  const specialistModules = ['testes', 'compras', 'marketing'];
  function responsibleDepartment(module) { return moduleDepartment[module] || null; }
  function canCreateModule(module) {
    if (module === 'liberacoes') return isAdmin();
    if (isAdmin()) return false;
    if (!operationalModules.includes(module) || currentUser?.department !== responsibleDepartment(module)) return false;
    if (specialistModules.includes(module)) return isManager();
    return true;
  }
  function isLocked(record) { return ['Aguardando aprovação', 'Aprovado'].includes(record.approvalStatus); }
  function isRejectedIdea(record) { return record?._module === 'ideias' && (record.approvalStatus === 'Reprovado' || ['Recusado', 'Reprovado'].includes(record.status)); }
  function canManageUsers() { return isAdmin(); }
  function sourceRecord(approval) { return records[approval.sourceModule]?.find(r => r.id === approval.sourceId); }
  function canReview(r) {
    const src = sourceRecord(r);
    if (!isManager() || !src || src.createdByEmail === currentUser.email) return false;
    const sameDepartment = ['P&D', 'Produção'].includes(currentUser.department) && r.department === currentUser.department;
    const testReviewedByProduction = r.sourceModule === 'testes' && currentUser.department === 'Produção';
    return sameDepartment || testReviewedByProduction;
  }
  function canEditRecord(r) {
    if (isRejectedIdea(r)) return false;
    if (r?._module === 'receitas' && (r.approvalStatus === 'Reprovado' || ['Recusado', 'Reprovado', 'Necessita ajustes'].includes(r.status))) return false;
    if (r?._module === 'testes' && (r.approvalStatus === 'Reprovado' || ['Reprovado', 'Recusado'].includes(r.status))) return false;
    if (isAdmin()) return false;
    if (r.department !== currentUser?.department) return false;
    if (r.approvalStatus === 'Aprovado' || r.status === 'Aprovado') return false;
    if (specialistModules.includes(r._module || '') && r._module !== 'testes') return false;
    if (isLocked(r)) return false;
    return r.createdByEmail === currentUser.email || isManager();
  }
  function prerequisites(module) {
    if (module === 'ideias') return true;
    if (module === 'projetos') return records.ideias.some(r => r.approvalStatus === 'Aprovado');
    if (module === 'produtos') return records.projetos.some(r => r.approvalStatus === 'Aprovado');
    if (module === 'receitas') return records.produtos.some(r => r.approvalStatus === 'Aprovado');
    if (module === 'testes') return records.receitas.some(r => r.approvalStatus === 'Aprovado');
    if (module === 'compras') return records.testes.some(r => r.status === 'Aprovado');
    if (module === 'marketing') return records.compras.some(r => r.status === 'Concluído');
    if (module === 'liberacoes') return records.marketing.some(r => r.status === 'Concluído') && records.compras.some(r => r.status === 'Concluído') && records.testes.some(r => r.status === 'Aprovado');
    return true;
  }
  function prerequisiteMessage(module) {
    const msg = { projetos: 'É necessário ter uma ideia aprovada.', produtos: 'É necessário ter um projeto aprovado.', receitas: 'É necessário ter um produto aprovado.', testes: 'É necessário ter uma receita aprovada.', compras: 'É necessário ter um teste de Qualidade aprovado.', marketing: 'É necessário ter uma análise de Compras concluída.', liberacoes: 'Qualidade, Compras e Marketing precisam estar concluídos antes da liberação final.' };
    return msg[module] || 'A etapa anterior ainda não foi aprovada.';
  }
  function relationOptions(module) {
    const label = r => `${r.name} (${r.code})`;
    if (module === 'projetos') return records.ideias.filter(r => r.approvalStatus === 'Aprovado').map(r => ({ value: r.id, label: label(r) }));
    if (module === 'produtos') return records.projetos.filter(r => r.approvalStatus === 'Aprovado').map(r => ({ value: r.id, label: label(r) }));
    if (module === 'receitas') return records.produtos.filter(r => r.approvalStatus === 'Aprovado').map(r => ({ value: r.id, label: label(r) }));
    if (module === 'testes') return records.receitas.filter(r => r.approvalStatus === 'Aprovado').map(r => ({ value: r.id, label: `${r.productName || 'Receita'} v${r.version || 1} (${r.code})` }));
    if (module === 'compras') return records.testes.filter(r => r.status === 'Aprovado').map(r => ({ value: r.id, label: `${r.productName || 'Produto'} - ${r.code}` }));
    if (module === 'marketing') return records.compras.filter(r => r.status === 'Concluído').map(r => ({ value: r.id, label: `${r.productName || 'Produto'} - ${r.code}` }));
    if (module === 'liberacoes') return records.marketing.filter(r => r.status === 'Concluído').map(r => ({ value: r.id, label: `${r.productName || 'Produto'} - ${r.code}` }));
    return [];
  }

  /* ----- formulários ----- */
  // A versão das receitas é numerada automaticamente pelo servidor (v1, v2, ...).
  const fieldSets = {
    ideias: [['name', 'Título da ideia', 'text', true], ['description', 'Descrição', 'textarea', true]],
    projetos: [['name', 'Nome do projeto', 'text', true], ['description', 'Descrição', 'textarea', true], ['ideaId', 'Ideia relacionada (opcional)', 'relation:projetos', false]],
    produtos: [['name', 'Nome do produto', 'text', true], ['description', 'Descrição', 'textarea', true], ['projectId', 'Projeto relacionado (opcional)', 'relation:produtos', false], ['launchDate', 'Data prevista para lançamento', 'date', true]],
    receitas: [['ingredientsFile', 'Arquivo de ingredientes', 'file', true], ['preparationFile', 'Arquivo do modo de preparo', 'file', true], ['measures', 'Medidas / quantidades', 'textarea', true], ['productId', 'Produto relacionado (opcional)', 'relation:receitas', false], ['observations', 'Observações', 'textarea', false]],
    testes: [['recipeId', 'Receita aprovada', 'relation:testes', true], ['observations', 'Resultado / o que deu certo ou errado', 'textarea', true], ['qualityResult', 'Resultado da Qualidade', 'selectQuality', true]],
    compras: [['testId', 'Teste de Qualidade aprovado', 'relation:compras', true], ['suppliers', 'Fornecedores', 'textarea', true], ['materials', 'Insumos / disponibilidade', 'textarea', true], ['costs', 'Custos e viabilidade de aquisição', 'textarea', true]],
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
    if (type === 'selectQuality') return `<div><label class="form-label" for="${id}">${label}</label><select class="form-select" id="${id}" name="${key}" ${req}>${optionList(['Aprovado', 'Reprovado'], value, 'Selecione o resultado')}</select></div>`;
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
    else if (profile === 'Gerente') allowed = ['P&D', 'Produção', 'Qualidade', 'Compras', 'Marketing'];
    departmentSelect.innerHTML = optionList(allowed, allowed.includes(current) ? current : '', 'Selecione um departamento');
    if (profile === 'ADM geral') departmentSelect.value = 'Administrativo';
    departmentSelect.disabled = false; // campos disabled não entram no FormData
  }
  function openAdd(module) {
    if (module === 'usuarios' && !canManageUsers()) { notify('Somente o ADM geral pode cadastrar usuários por esta página.'); return; }
    if (module === 'aprovacoes') { notify('Este módulo é gerenciado pelo fluxo do sistema.'); return; }
    if (module !== 'usuarios' && !canCreateModule(module)) { notify(`Esta etapa é responsabilidade do departamento ${responsibleDepartment(module) || 'dos gerentes envolvidos / ADM'}.`); return; }
    if (!prerequisites(module)) { notify(prerequisiteMessage(module)); return; }
    editingRecordId = null;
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
    if (module === 'usuarios' && !canManageUsers()) { notify('Somente o ADM geral pode alterar perfil ou departamento de usuários.'); return; }
    if (module === 'aprovacoes') {
      if (!canReview(record)) { notify('Você não tem permissão para decidir esta aprovação.'); return; }
      if (record.status !== 'Aguardando aprovação') { notify('Esta solicitação já foi decidida.'); return; }
      editingRecordId = id; $('#recordForm').dataset.module = module; $('#recordForm').dataset.mode = 'edit';
      $('#recordModalTitle').textContent = 'Analisar solicitação'; $('#recordModalSubtitle').textContent = `${record.item} · ${record.code}`;
      $('#recordFields').innerHTML = `<div class="field-stack"><div><label class="form-label">Etapa</label><input class="form-control" value="${safe(record.stageLabel || record.type)}" disabled></div><div><label class="form-label">Produto / ideia</label><input class="form-control" value="${safe(record.productLabel || record.item)}" disabled></div><div><label class="form-label">ID do item</label><input class="form-control" value="${safe(record.sourceCode || record.sourceId)}" disabled></div><div><label class="form-label">Detalhes para análise</label><textarea class="form-control" rows="4" disabled>${safe(record.details || '—')}</textarea></div><div><label class="form-label">Nº solicitação</label><input class="form-control" value="${safe(record.requestNo)}" disabled></div><div><label class="form-label">Departamento</label><input class="form-control" value="${safe(record.department)}" disabled></div><div><label class="form-label" for="field-status">Decisão</label><select class="form-select" id="field-status" name="status" required><option>Aguardando aprovação</option><option>Aprovado</option><option>Reprovado</option></select></div></div>`;
      recordModal.show(); return;
    }
    if (module === 'liberacoes') {
      if (!isAdmin()) { notify('Somente o ADM pode alterar a liberação final.'); return; }
      if (record.releaseDecision === 'Liberar produto' || record.status === 'Liberar produto') { notify('A decisão de liberação já foi concluída e não pode ser alterada.'); return; }
    } else if (module !== 'usuarios') {
      record._module = module;
      if (!canEditRecord(record)) { notify('Você não tem permissão para editar este registro.'); return; }
    }
    editingRecordId = id; $('#recordForm').dataset.module = module; $('#recordForm').dataset.mode = 'edit';
    $('#recordModalTitle').textContent = `Editar ${labels[module]}`;
    $('#recordModalSubtitle').textContent = 'Atualize os dados permitidos para este registro.';
    // O relacionamento com a etapa anterior não muda na edição: preserva o histórico do fluxo.
    const fields = (fieldSets[module] || []).filter(f => f[0] !== 'newPassword' && !['ideaId', 'projectId', 'productId', 'recipeId', 'testId', 'purchaseId', 'marketingId'].includes(f[0]));
    let html = fields.map(f => fieldMarkup(f, module, record)).join('');
    if (approvalModules.includes(module)) html += `<div><label class="form-label">Status</label><input class="form-control" value="${safe(record.status || 'Em andamento')}" disabled></div><div><label class="form-label">Aprovação</label><input class="form-control" value="${safe(record.approvalStatus || 'Pendente')}" disabled></div>`;
    $('#recordFields').innerHTML = `<div class="field-stack">${html}</div>`;
    if (module === 'usuarios') { const p = $('#field-profile'), d = $('#field-department'); syncAdminDepartment(p, d); p?.addEventListener('change', () => syncAdminDepartment(p, d)); }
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
    if (module === 'usuarios' && data.profile === 'ADM geral') data.department = 'Administrativo';

    if (mode === 'edit' && module === 'aprovacoes') {
      if (!['Aprovado', 'Reprovado'].includes(data.status)) { recordModal.hide(); return; }
      const ok = await run(() => plmApi('POST', `/api/aprovacoes/${editingRecordId}/decisao`, { status: data.status }), `Solicitação ${data.status === 'Aprovado' ? 'aprovada' : 'reprovada'}.`);
      if (ok) recordModal.hide();
      return;
    }
    const isEdit = mode === 'edit';
    const request = () => isEdit ? plmApi('PUT', `/api/registros/${module}/${editingRecordId}`, data) : plmApi('POST', `/api/registros/${module}`, data);
    const okMessage = module === 'usuarios' ? (isEdit ? 'Usuário atualizado.' : 'Usuário cadastrado e exibido na lista.') : (isEdit ? 'Registro atualizado.' : `${labels[module][0].toUpperCase() + labels[module].slice(1)} salvo em elaboração.`);
    const ok = await run(request, okMessage);
    if (ok) { recordModal.hide(); form.reset(); }
  }
  $('#recordForm').addEventListener('submit', saveRecordForm);

  /* ----- ações das tabelas ----- */
  function canDeleteRecord(module, r) {
    if (module === 'usuarios') return isAdmin() && r.profile !== 'ADM geral' && String(r.email || '').toLowerCase() !== String(currentUser?.email || '').toLowerCase();
    return isAdmin() && module === 'ideias' && (r.status === 'Recusado' || r.approvalStatus === 'Reprovado');
  }
  function deleteButton(module, r) { return canDeleteRecord(module, r) ? `<button class="btn btn-sm btn-outline-danger ms-1" data-delete="${module}" data-id="${safe(r.id)}" title="Mover para a lixeira" aria-label="Excluir">🗑️</button>` : ''; }
  function deleteRecord(module, id) {
    const r = records[module]?.find(x => x.id === id);
    if (!r || !canDeleteRecord(module, r)) { notify('Somente o administrador pode excluir registros.'); return; }
    if (!confirm(`Mover este ${labels[module]} para a lixeira?`)) return;
    run(() => plmApi('DELETE', `/api/registros/${module}/${id}`), 'Item movido para a lixeira.');
  }
  function restoreTrash(id) { if (isAdmin()) run(() => plmApi('POST', `/api/lixeira/${encodeURIComponent(id)}/restaurar`), 'Item restaurado com sucesso.'); }
  function emptyTrash() {
    if (!isAdmin()) { notify('Somente o administrador pode esvaziar a lixeira.'); return; }
    if (!records.lixeira.length) { notify('A lixeira já está vazia.'); return; }
    if (!confirm('Esvaziar a lixeira? Esta ação excluirá permanentemente todos os itens e não poderá ser desfeita.')) return;
    run(() => plmApi('DELETE', '/api/lixeira'), 'Lixeira esvaziada com sucesso.');
  }
  function submitForApproval(module, id) { run(() => plmApi('POST', `/api/registros/${module}/${id}/enviar-aprovacao`), 'Etapa concluída e enviada ao gerente para aprovação.'); }
  function createNewVersion(module, id) { run(() => plmApi('POST', `/api/registros/${module}/${id}/nova-versao`), 'Nova versão criada. Edite-a antes de enviar para aprovação.'); }

  function actionButtons(module, r) {
    if (module === 'lixeira') return isAdmin() ? `<button class="btn btn-sm btn-outline-dark" data-restore="${safe(r.id)}">↩ Restaurar</button>` : '';
    if (module === 'aprovacoes') {
      const analyze = canReview(r) && r.status === 'Aguardando aprovação' ? `<button class="btn btn-sm btn-outline-dark" data-edit="aprovacoes" data-id="${safe(r.id)}">Analisar</button>` : '';
      return analyze || '<span class="text-secondary">—</span>';
    }
    if (module === 'liberacoes') return isAdmin() && r.releaseDecision !== 'Liberar produto' && r.status !== 'Liberar produto' ? `<button class="btn btn-sm btn-outline-dark" data-edit="liberacoes" data-id="${safe(r.id)}">Editar decisão</button>` : '<span class="text-secondary">' + (r.releaseDecision === 'Liberar produto' || r.status === 'Liberar produto' ? 'Decisão final bloqueada' : 'Somente visualização') + '</span>';
    if (module === 'usuarios') return isAdmin() ? `<button class="btn btn-sm btn-outline-dark" data-edit="usuarios" data-id="${safe(r.id)}">Editar</button>${deleteButton(module, r)}` : '<span class="text-secondary">Somente ADM</span>';
    if (operationalModules.includes(module)) {
      r._module = module;
      const rejected = r.approvalStatus === 'Reprovado' || ['Recusado', 'Reprovado', 'Necessita ajustes'].includes(r.status);
      const edit = canEditRecord(r) ? `<button class="btn btn-sm btn-outline-dark me-1" data-edit="${module}" data-id="${safe(r.id)}">Editar</button>` : '';
      const submit = approvalModules.includes(module) && !isRejectedIdea(r) && (!isManager() || module === 'testes') && !isAdmin() && !isLocked(r) && r.approvalStatus !== 'Reprovado' && r.status !== 'Reprovado' && r.department === currentUser?.department && r.createdByEmail === currentUser.email ? `<button class="btn btn-sm btn-primary" data-submit-approval="${module}" data-id="${safe(r.id)}">Enviar p/ aprovação</button>` : '';
      const files = module === 'receitas' ? `${r.ingredientsFileUrl ? `<a class="btn btn-sm btn-outline-secondary ms-1" href="${safe(r.ingredientsFileUrl)}" download>Ingredientes</a>` : ''}${r.preparationFileUrl ? `<a class="btn btn-sm btn-outline-secondary ms-1" href="${safe(r.preparationFileUrl)}" download>Preparo</a>` : ''}` : '';
      const newVersion = (module === 'receitas' && rejected && currentUser?.department === 'Produção' && !isAdmin()) ? `<button class="btn btn-sm btn-outline-primary ms-1" data-new-version="receitas" data-id="${safe(r.id)}">Nova versão</button>` : '';
      const newTestVersion = (module === 'testes' && (r.status === 'Reprovado' || r.approvalStatus === 'Reprovado' || r.status === 'Recusado') && currentUser?.department === 'Qualidade' && !isAdmin()) ? `<button class="btn btn-sm btn-outline-primary ms-1" data-new-version="testes" data-id="${safe(r.id)}">Nova versão</button>` : '';
      return edit + submit + newVersion + newTestVersion + files + deleteButton(module, r) || '<span class="text-secondary">Bloqueado</span>';
    }
    return '<span class="text-secondary">—</span>';
  }

  /* ----- tabelas ----- */
  function rowFor(module, r) {
    if (module === 'lixeira') { const x = r.record || {}; const processo = labels[r.originalModule] || r.originalModule; const ident = x.name || x.productName || x.recipeName || x.commercialName || x.email || 'Registro'; return [x.code || '—', ident, processo, formatDate(r.deletedAt), r.deletedBy || 'Administrador']; }
    if (module === 'usuarios') return [r.name, r.email, r.phone, r.profile, r.department];
    return [];
  }
  // Preenche as colunas pelo NOME do cabeçalho do HTML (não pela posição).
  function columnValues(module, r) {
    const st = r.status, ap = r.approvalStatus || 'Pendente', dt = formatDate(r.date);
    const common = { 'CÓDIGO': r.code, 'RESPONSÁVEL': r.responsible, 'DEPARTAMENTO': r.department, 'PERFIL': r.profile, 'STATUS': st, 'APROVAÇÃO': ap, 'DATA': dt, 'DATA DE CRIAÇÃO': dt };
    const maps = {
      ideias: { ...common, 'IDEIA': r.name, 'DESCRIÇÃO': r.description },
      projetos: { ...common, 'IDIDEIA': r.ideaCode || '—', 'PROJETO': r.name, 'DESCRIÇÃO': r.description },
      produtos: { ...common, 'PRODUTO': r.name, 'DESCRIÇÃO': r.description, 'IDPROJETO': r.projectCode || '—', 'PROJETO RELACIONADO': r.projectName, 'DATA DE LANÇAMENTO': formatDate(r.releaseDate || r.launchDate) },
      receitas: { ...common, 'IDPRODUTO': r.productCode || '—', 'PRODUTO': r.productName, 'INGREDIENTES': r.ingredientsFileName, 'MODO DE PREPARO': r.preparationFileName, 'MEDIDAS': r.measures, 'OBSERVAÇÃO': r.observations, 'VERSÃO': `v${r.version || 1}` },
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
    return rowFor(module, r);
  }
  function renderModule(module) {
    const tbody = $(`#tbody-${module}`); if (!tbody) return; tbody.innerHTML = '';
    let list = records[module];
    if (module === 'aprovacoes') list = list.filter(r => approvalModules.includes(r.sourceModule));
    if (module === 'lixeira') list = list.filter(r => ['ideias', 'usuarios'].includes(r.originalModule));
    if (module === 'usuarios' && !isAdmin()) list = [];
    if (!list.length) {
      const tr = document.createElement('tr'); tr.className = 'empty-row';
      tr.innerHTML = `<td colspan="${$(`#page-${module} thead tr`).children.length}"><div class="empty-state-icon">＋</div><div class="empty-state-title">Nenhum ${labels[module]} cadastrado</div><div class="empty-state-hint">${module === 'aprovacoes' ? 'As solicitações aparecerão quando um item for enviado para aprovação.' : `Clique em “Adicionar ${labels[module]}” para começar.`}</div></td>`;
      tbody.appendChild(tr); return;
    }
    list.forEach(r => {
      const tr = document.createElement('tr');
      tr.innerHTML = valuesFor(module, r).map(v => `<td>${safe(v || '—')}</td>`).join('') + `<td>${actionButtons(module, r)}</td>`;
      tbody.appendChild(tr);
    });
  }
  function applyPermissions() {
    $$('[data-add="usuarios"]').forEach(b => b.classList.toggle('d-none', !canManageUsers()));
    $$('[data-add="aprovacoes"]').forEach(b => b.classList.add('d-none'));
    $$('[data-add="liberacoes"]').forEach(b => b.classList.toggle('d-none', !isAdmin()));
    $$('[data-add]').forEach(b => { const m = b.dataset.add; if (operationalModules.includes(m)) { b.classList.toggle('d-none', !canCreateModule(m)); b.disabled = !prerequisites(m); b.title = b.disabled ? prerequisiteMessage(m) : ''; } });
    $$('[data-page="usuarios"],[data-page="lixeira"]').forEach(a => a.classList.toggle('d-none', !isAdmin()));
    $$('.nav-label').forEach(el => { if (el.textContent.trim() === 'ADMINISTRAÇÃO') el.classList.toggle('d-none', !isAdmin()); });
  }
  function renderAll() { applyPermissions(); modules.forEach(renderModule); }

  document.addEventListener('click', e => {
    const b = e.target.closest('[data-edit]'); if (b) openEdit(b.dataset.edit, b.dataset.id);
    const sbtn = e.target.closest('[data-submit-approval]'); if (sbtn) submitForApproval(sbtn.dataset.submitApproval, sbtn.dataset.id);
    const dbtn = e.target.closest('[data-delete]'); if (dbtn) deleteRecord(dbtn.dataset.delete, dbtn.dataset.id);
    const rb = e.target.closest('[data-restore]'); if (rb) restoreTrash(rb.dataset.restore);
    const eb = e.target.closest('[data-empty-trash]'); if (eb) emptyTrash();
    const nv = e.target.closest('[data-new-version]'); if (nv) createNewVersion(nv.dataset.newVersion, nv.dataset.id);
  });
  $$('[data-search]').forEach(input => input.addEventListener('input', () => {
    const module = input.dataset.search, query = input.value.toLocaleLowerCase('pt-BR');
    const tbody = $(`#tbody-${module}`); if (!tbody) return;
    $$('tr', tbody).forEach(tr => { if (tr.classList.contains('empty-row')) return; tr.hidden = !tr.textContent.toLocaleLowerCase('pt-BR').includes(query); });
  }));

  /* ----- exportação de relatórios (CSV) ----- */
  function addExportButton() {
    if (!exportable.includes(currentModule)) return;
    const heading = $('.page-heading'); if (!heading) return;
    const actions = document.createElement('div'); actions.className = 'heading-actions';
    [...heading.children].filter(el => el.matches('button, a')).forEach(el => actions.appendChild(el));
    const link = document.createElement('a');
    link.className = 'btn btn-outline-secondary'; link.href = `/api/relatorios/${currentModule}`; link.download = '';
    link.textContent = 'Exportar CSV';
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

  /* ----- inicialização ----- */
  addExportButton();
  try { await reload(); } catch (err) { fail(err); }
  if ($('#dashboardRoot')) { renderDashboard(); setInterval(renderDashboard, 30000); }
});
