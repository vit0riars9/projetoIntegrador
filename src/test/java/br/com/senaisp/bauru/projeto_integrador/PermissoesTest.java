package br.com.senaisp.bauru.projeto_integrador;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import br.com.senaisp.bauru.projeto_integrador.model.Modulo;
import br.com.senaisp.bauru.projeto_integrador.model.Regras;
import br.com.senaisp.bauru.projeto_integrador.model.Registro;
import br.com.senaisp.bauru.projeto_integrador.model.Usuario;
import br.com.senaisp.bauru.projeto_integrador.service.Permissoes;

class PermissoesTest {

	private static Usuario usuario(String email, String perfil, String departamento) {
		Usuario u = new Usuario();
		u.setEmail(email);
		u.setPerfil(perfil);
		u.setDepartamento(departamento);
		return u;
	}

	private static Registro registro(Modulo m, String criadoPor, String departamento, String aprovacao) {
		Registro r = new Registro();
		r.setModulo(m);
		r.setCriadoPorEmail(criadoPor);
		r.setDepartamento(departamento);
		r.setStatus(Regras.EM_ANDAMENTO);
		r.setAprovacaoStatus(aprovacao);
		return r;
	}

	@Test
	void colaboradorDePedCriaIdeiaMasNaoReceita() {
		Usuario colab = usuario("a@x", Usuario.PERFIL_COLABORADOR, Regras.DEP_PED);
		assertTrue(Permissoes.podeCriar(Modulo.IDEIAS, colab));
		assertFalse(Permissoes.podeCriar(Modulo.RECEITAS, colab));
	}

	@Test
	void admNaoAlteraEtapasOperacionaisMasCriaLiberacao() {
		Usuario adm = usuario("adm@x", Usuario.PERFIL_ADM, Regras.DEP_ADMINISTRATIVO);
		assertFalse(Permissoes.podeCriar(Modulo.IDEIAS, adm));
		assertTrue(Permissoes.podeCriar(Modulo.LIBERACOES, adm));
	}

	@Test
	void testeEFeitoPeloColaboradorDeProducaoEComprasSoGerente() {
		assertTrue(Permissoes.podeCriar(Modulo.TESTES, usuario("p@x", Usuario.PERFIL_COLABORADOR, Regras.DEP_PRODUCAO)));
		assertFalse(Permissoes.podeCriar(Modulo.TESTES, usuario("g@x", Usuario.PERFIL_GERENTE, Regras.DEP_PRODUCAO)));
		assertTrue(Permissoes.podeCriar(Modulo.COMPRAS, usuario("c@x", Usuario.PERFIL_GERENTE, Regras.DEP_COMPRAS)));
		assertFalse(Permissoes.podeCriar(Modulo.COMPRAS, usuario("c@x", Usuario.PERFIL_COLABORADOR, Regras.DEP_COMPRAS)));
	}

	@Test
	void cadaDepartamentoAcessaSoAsProprias() {
		Usuario compras = usuario("c@x", Usuario.PERFIL_GERENTE, Regras.DEP_COMPRAS);
		assertTrue(Permissoes.podeAcessar(Modulo.COMPRAS, compras));
		assertFalse(Permissoes.podeAcessar(Modulo.RECEITAS, compras));
		assertFalse(Permissoes.podeAcessar(Modulo.APROVACOES, compras));
		assertFalse(Permissoes.podeAcessar(Modulo.LIBERACOES, compras));
		assertTrue(Permissoes.podeAcessar(Modulo.LIBERACOES, usuario("adm@x", Usuario.PERFIL_ADM, Regras.DEP_ADMINISTRATIVO)));
	}

	@Test
	void aprovacoesSoParaGerentesDePedEProducao() {
		assertTrue(Permissoes.podeAcessar(Modulo.APROVACOES, usuario("g@x", Usuario.PERFIL_GERENTE, Regras.DEP_PED)));
		assertFalse(Permissoes.podeAcessar(Modulo.APROVACOES, usuario("a@x", Usuario.PERFIL_COLABORADOR, Regras.DEP_PED)));
		assertEquals(2, Permissoes.modulosParaAprovar(usuario("g@x", Usuario.PERFIL_GERENTE, Regras.DEP_PRODUCAO)).size());
		assertTrue(Permissoes.modulosParaAprovar(usuario("g@x", Usuario.PERFIL_GERENTE, Regras.DEP_PRODUCAO))
				.contains(Modulo.TESTES));
	}

	@Test
	void registroAguardandoAprovacaoFicaTravado() {
		Usuario dono = usuario("a@x", Usuario.PERFIL_COLABORADOR, Regras.DEP_PED);
		Registro r = registro(Modulo.IDEIAS, "a@x", Regras.DEP_PED, Regras.PENDENTE);
		assertTrue(Permissoes.podeEditar(r, dono));
		r.setAprovacaoStatus(Regras.AGUARDANDO);
		assertFalse(Permissoes.podeEditar(r, dono));
	}

	@Test
	void ideiaRejeitadaNaoPodeSerEditadaNemReenviada() {
		Usuario dono = usuario("a@x", Usuario.PERFIL_COLABORADOR, Regras.DEP_PED);
		Registro r = registro(Modulo.IDEIAS, "a@x", Regras.DEP_PED, Regras.REPROVADO);
		r.setStatus(Regras.RECUSADO);
		assertFalse(Permissoes.podeEditar(r, dono));
		assertFalse(Permissoes.podeEnviarParaAprovacao(r, dono));
	}

	@Test
	void gerenteNaoEnviaParaAprovacaoNemAprovaOQueCriou() {
		Usuario gerente = usuario("g@x", Usuario.PERFIL_GERENTE, Regras.DEP_PED);
		Registro origem = registro(Modulo.IDEIAS, "g@x", Regras.DEP_PED, Regras.PENDENTE);
		assertFalse(Permissoes.podeEnviarParaAprovacao(origem, gerente));
		origem.setAprovacaoStatus(Regras.AGUARDANDO);
		Registro ap = registro(Modulo.APROVACOES, "g@x", Regras.DEP_PED, Regras.NAO_SE_APLICA);
		assertFalse(Permissoes.podeRevisar(ap, origem, gerente));
	}

	@Test
	void gerenteDoMesmoDepartamentoAprovaItemDaEquipe() {
		Usuario gerente = usuario("g@x", Usuario.PERFIL_GERENTE, Regras.DEP_PED);
		Registro origem = registro(Modulo.IDEIAS, "a@x", Regras.DEP_PED, Regras.AGUARDANDO);
		Registro ap = registro(Modulo.APROVACOES, "a@x", Regras.DEP_PED, Regras.NAO_SE_APLICA);
		assertTrue(Permissoes.podeRevisar(ap, origem, gerente));
		assertFalse(Permissoes.podeRevisar(ap, origem, usuario("p@x", Usuario.PERFIL_GERENTE, Regras.DEP_PRODUCAO)));
	}

	@Test
	void testeEAprovadoPeloGerenteDeProducao() {
		Registro origem = registro(Modulo.TESTES, "p@x", Regras.DEP_PRODUCAO, Regras.AGUARDANDO);
		Registro ap = registro(Modulo.APROVACOES, "p@x", Regras.DEP_PRODUCAO, Regras.NAO_SE_APLICA);
		assertTrue(Permissoes.podeRevisar(ap, origem, usuario("g@x", Usuario.PERFIL_GERENTE, Regras.DEP_PRODUCAO)));
		assertFalse(Permissoes.podeRevisar(ap, origem, usuario("g@x", Usuario.PERFIL_GERENTE, Regras.DEP_PED)));
	}

	@Test
	void formulacaoDeReceitaFicaRestritaAProducaoEAdm() {
		assertTrue(Permissoes.veDadosTecnicosDeReceita(usuario("p@x", Usuario.PERFIL_COLABORADOR, Regras.DEP_PRODUCAO)));
		assertFalse(Permissoes.veDadosTecnicosDeReceita(usuario("m@x", Usuario.PERFIL_GERENTE, Regras.DEP_MARKETING)));
	}

	@Test
	void soAdmExcluiItensReprovados() {
		Usuario adm = usuario("adm@x", Usuario.PERFIL_ADM, Regras.DEP_ADMINISTRATIVO);
		Registro rej = registro(Modulo.PROJETOS, "a@x", Regras.DEP_PED, Regras.REPROVADO);
		assertTrue(Permissoes.podeExcluir(rej, adm));
		assertFalse(Permissoes.podeExcluir(rej, usuario("a@x", Usuario.PERFIL_COLABORADOR, Regras.DEP_PED)));
		assertFalse(Permissoes.podeExcluir(registro(Modulo.PROJETOS, "a@x", Regras.DEP_PED, Regras.PENDENTE), adm));
	}
}
