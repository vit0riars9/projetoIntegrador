package br.com.senaisp.bauru.projeto_integrador.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import br.com.senaisp.bauru.projeto_integrador.model.Registro;
import br.com.senaisp.bauru.projeto_integrador.model.Usuario;
import br.com.senaisp.bauru.projeto_integrador.repository.RegistroRepository;

/** Lixeira do administrador: exclusão reversível de ideias, projetos, produtos, receitas e testes. */
@Service
public class LixeiraService {

	private final RegistroRepository registros;
	private final Serializador serializador;

	public LixeiraService(RegistroRepository registros, Serializador serializador) {
		this.registros = registros;
		this.serializador = serializador;
	}

	@Transactional(readOnly = true)
	public List<Map<String, Object>> listar(Usuario admin) {
		List<Map<String, Object>> itens = new ArrayList<>();
		if (!admin.isAdmin()) {
			return itens;
		}
		for (Registro r : registros.findByExcluidoTrueOrderByIdAsc()) {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("id", String.valueOf(r.getId()));
			m.put("originalModule", r.getModulo().getChave());
			m.put("record", serializador.registro(r, admin));
			m.put("deletedAt", r.getExcluidoEm() == null ? null : r.getExcluidoEm().toString());
			m.put("deletedBy", r.getExcluidoPor());
			itens.add(m);
		}
		return itens;
	}

	@Transactional
	public void restaurar(long id, Usuario admin) {
		exigirAdmin(admin);
		Registro r = registros.findById(id).filter(Registro::isExcluido)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Item não encontrado na lixeira."));
		r.setExcluido(false);
		r.setExcluidoEm((LocalDate) null);
		r.setExcluidoPor(null);
		registros.save(r);
	}

	/** Exclusão definitiva de tudo que está na lixeira. */
	@Transactional
	public void esvaziar(Usuario admin) {
		exigirAdmin(admin);
		registros.deleteAll(registros.findByExcluidoTrueOrderByIdAsc());
	}

	private void exigirAdmin(Usuario u) {
		if (!u.isAdmin()) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Somente o administrador acessa a lixeira.");
		}
	}
}
