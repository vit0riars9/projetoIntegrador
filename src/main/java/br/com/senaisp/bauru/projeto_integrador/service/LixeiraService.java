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

import br.com.senaisp.bauru.projeto_integrador.model.Modulo;
import br.com.senaisp.bauru.projeto_integrador.model.Registro;
import br.com.senaisp.bauru.projeto_integrador.model.Usuario;
import br.com.senaisp.bauru.projeto_integrador.repository.RegistroRepository;
import br.com.senaisp.bauru.projeto_integrador.repository.UsuarioRepository;

/** Lixeira do administrador: exclusão reversível de ideias e usuários. */
@Service
public class LixeiraService {

	private final RegistroRepository registros;
	private final UsuarioRepository usuarios;
	private final Serializador serializador;

	public LixeiraService(RegistroRepository registros, UsuarioRepository usuarios, Serializador serializador) {
		this.registros = registros;
		this.usuarios = usuarios;
		this.serializador = serializador;
	}

	@Transactional(readOnly = true)
	public List<Map<String, Object>> listar(Usuario admin) {
		List<Map<String, Object>> itens = new ArrayList<>();
		if (!admin.isAdmin()) {
			return itens;
		}
		for (Registro r : registros.findByExcluidoTrueOrderByIdAsc()) {
			itens.add(item(r.getModulo().getChave() + "-" + r.getId(), r.getModulo().getChave(),
					serializador.registro(r, admin), r.getExcluidoEm(), r.getExcluidoPor()));
		}
		for (Usuario u : usuarios.findByExcluidoTrueOrderByIdAsc()) {
			itens.add(item("usuarios-" + u.getId(), "usuarios", serializador.usuario(u), u.getExcluidoEm(),
					u.getExcluidoPor()));
		}
		return itens;
	}

	@Transactional
	public void restaurar(String chave, Usuario admin) {
		exigirAdmin(admin);
		int traco = chave.lastIndexOf('-');
		if (traco < 0) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Item da lixeira inválido.");
		}
		String modulo = chave.substring(0, traco);
		long id;
		try {
			id = Long.parseLong(chave.substring(traco + 1));
		} catch (NumberFormatException e) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Item da lixeira inválido.");
		}
		if ("usuarios".equals(modulo)) {
			Usuario u = usuarios.findById(id).filter(Usuario::isExcluido)
					.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Item não encontrado na lixeira."));
			if (usuarios.existsByEmailIgnoreCaseAndExcluidoFalseOrUsernameIgnoreCaseAndExcluidoFalse(u.getEmail(),
					u.getUsername())) {
				throw new ResponseStatusException(HttpStatus.CONFLICT,
						"Não foi possível restaurar: já existe outro usuário com este e-mail ou nome de usuário.");
			}
			u.setExcluido(false);
			u.setExcluidoEm(null);
			u.setExcluidoPor(null);
			usuarios.save(u);
			return;
		}
		Registro r = registros.findById(id).filter(Registro::isExcluido)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Item não encontrado na lixeira."));
		r.setExcluido(false);
		r.setExcluidoEm(null);
		r.setExcluidoPor(null);
		registros.save(r);
	}

	/** Exclusão definitiva de tudo que está na lixeira. */
	@Transactional
	public void esvaziar(Usuario admin) {
		exigirAdmin(admin);
		registros.deleteAll(registros.findByExcluidoTrueOrderByIdAsc());
		usuarios.deleteAll(usuarios.findByExcluidoTrueOrderByIdAsc());
	}

	private void exigirAdmin(Usuario u) {
		if (!u.isAdmin()) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Somente o administrador acessa a lixeira.");
		}
	}

	private Map<String, Object> item(String id, String modulo, Map<String, Object> registro, LocalDate em, String por) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", id);
		m.put("originalModule", modulo);
		m.put("record", registro);
		m.put("deletedAt", em == null ? null : em.toString());
		m.put("deletedBy", por);
		return m;
	}
}
