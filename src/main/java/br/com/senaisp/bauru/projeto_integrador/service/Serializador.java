package br.com.senaisp.bauru.projeto_integrador.service;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Component;

import br.com.senaisp.bauru.projeto_integrador.model.Modulo;
import br.com.senaisp.bauru.projeto_integrador.model.Regras;
import br.com.senaisp.bauru.projeto_integrador.model.Registro;
import br.com.senaisp.bauru.projeto_integrador.model.Usuario;

/**
 * Converte entidades no formato JSON usado pelo front-end (ids como texto, chaves em inglês nos
 * campos do formulário) e aplica a proteção das receitas.
 */
@Component
public class Serializador {

	public Map<String, Object> registro(Registro r, Usuario quem) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.putAll(r.getCampos());
		m.remove("ingredientsFileData");
		m.remove("preparationFileData");
		m.put("id", String.valueOf(r.getId()));
		m.put("code", r.getCodigo());
		m.put("date", r.getData() == null ? null : r.getData().toString());
		m.put("updatedAt", r.getAtualizadoEm() == null ? null : r.getAtualizadoEm().toString());
		m.put("status", r.getStatus());
		m.put("approvalStatus", r.getAprovacaoStatus());
		m.put("department", r.getDepartamento());
		m.put("profile", r.getPerfil());
		m.put("responsible", r.getResponsavel());
		m.put("createdByEmail", r.getCriadoPorEmail());
		if (r.getVersao() != null) {
			m.put("version", r.getVersao());
		}
		if (r.getModulo() == Modulo.RECEITAS) {
			if (Permissoes.veDadosTecnicosDeReceita(quem)) {
				if (!r.campo("ingredientsFileData").isEmpty()) {
					m.put("ingredientsFileUrl", "/api/registros/receitas/" + r.getId() + "/arquivo/ingredientes");
				}
				if (!r.campo("preparationFileData").isEmpty()) {
					m.put("preparationFileUrl", "/api/registros/receitas/" + r.getId() + "/arquivo/preparo");
				}
			} else {
				m.put("measures", Regras.ACESSO_RESTRITO);
				m.put("observations", Regras.ACESSO_RESTRITO);
				m.put("ingredientsFileName", Regras.ACESSO_RESTRITO);
				m.put("preparationFileName", Regras.ACESSO_RESTRITO);
				m.put("restricted", true);
			}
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
