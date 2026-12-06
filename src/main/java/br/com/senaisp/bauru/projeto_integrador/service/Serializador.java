package br.com.senaisp.bauru.projeto_integrador.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import br.com.senaisp.bauru.projeto_integrador.model.Modulo;
import br.com.senaisp.bauru.projeto_integrador.model.Registro;
import br.com.senaisp.bauru.projeto_integrador.model.Usuario;

/**
 * Converte entidades no formato JSON usado pelo front-end (ids como texto, chaves em inglês nos
 * campos do formulário). Aplica o controle de acesso aos dados: quem não tem acesso à etapa
 * recebe apenas os campos de referência necessários para preencher os formulários da sua etapa
 * (ex.: Compras vê o código e o nome do produto dos testes aprovados, nunca a descrição do teste).
 */
@Component
public class Serializador {

	/** Campos de referência liberados para departamentos sem acesso à etapa. */
	private static final Set<String> REFERENCIA = Set.of("name", "productId", "productName", "projectName",
			"ideaName", "ideaCode", "projectCode", "productCode", "recipeCode", "recipeName", "ideaId", "projectId",
			"recipeId", "testId", "purchaseId", "marketingId");

	public Map<String, Object> registro(Registro r, Usuario quem) {
		boolean completo = Permissoes.podeAcessar(r.getModulo(), quem);
		Map<String, Object> m = new LinkedHashMap<>();
		for (Map.Entry<String, String> e : r.getCampos().entrySet()) {
			String chave = e.getKey();
			if (chave.endsWith("FileData")) {
				continue; // arquivos são baixados por rota própria
			}
			if (completo || REFERENCIA.contains(chave)) {
				m.put(chave, e.getValue());
			}
		}
		m.put("id", String.valueOf(r.getId()));
		m.put("code", r.getCodigo());
		m.put("date", r.getData() == null ? null : r.getData().toString());
		m.put("status", r.getStatus());
		m.put("approvalStatus", r.getAprovacaoStatus());
		m.put("department", r.getDepartamento());
		m.put("createdByEmail", r.getCriadoPorEmail());
		if (r.getVersao() != null) {
			m.put("version", r.getVersao());
		}
		if (completo) {
			m.put("updatedAt", r.getAtualizadoEm() == null ? null : r.getAtualizadoEm().toString());
			m.put("profile", r.getPerfil());
			m.put("responsible", r.getResponsavel());
			if (r.getModulo() == Modulo.RECEITAS && Permissoes.veDadosTecnicosDeReceita(quem)) {
				if (!r.campo("ingredientsFileData").isEmpty()) {
					m.put("ingredientsFileUrl", "/api/registros/receitas/" + r.getId() + "/arquivo/ingredientes");
				}
				if (!r.campo("preparationFileData").isEmpty()) {
					m.put("preparationFileUrl", "/api/registros/receitas/" + r.getId() + "/arquivo/preparo");
				}
			}
		} else {
			m.put("restricted", true);
		}
		return m;
	}

	public Map<String, Object> usuario(Usuario u) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", String.valueOf(u.getId()));
		m.put("code", u.getCodigo());
		m.put("username", u.getUsername());
		m.put("name", u.getNome());
		m.put("phone", u.getTelefone());
		m.put("email", u.getEmail());
		m.put("department", u.getDepartamento());
		m.put("profile", u.getPerfil());
		m.put("date", u.getDataCriacao() == null ? null : u.getDataCriacao().toString());
		return m;
	}
}
