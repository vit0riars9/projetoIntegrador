package br.com.senaisp.bauru.projeto_integrador.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import br.com.senaisp.bauru.projeto_integrador.model.Modulo;
import br.com.senaisp.bauru.projeto_integrador.model.Registro;

public interface RegistroRepository extends JpaRepository<Registro, Long> {

	/** Registros ativos (fora da lixeira) de um módulo, em ordem de criação. */
	List<Registro> findByModuloAndExcluidoFalseOrderByIdAsc(Modulo modulo);

	/** Todos os registros de um módulo, inclusive os da lixeira (usado para gerar códigos únicos). */
	List<Registro> findByModulo(Modulo modulo);

	List<Registro> findByExcluidoTrueOrderByIdAsc();

	List<Registro> findByModuloAndOrigemIdAndExcluidoFalse(Modulo modulo, Long origemId);

	/** Conta registros ativos de um módulo com determinado status. */
	@Query("select count(r) from Registro r where r.modulo = :modulo and r.excluido = false and r.status = :status")
	long contarPorStatus(@Param("modulo") Modulo modulo, @Param("status") String status);

	/** Conta registros ativos de um módulo com determinada situação de aprovação. */
	@Query("select count(r) from Registro r where r.modulo = :modulo and r.excluido = false and r.aprovacaoStatus = :ap")
	long contarPorAprovacao(@Param("modulo") Modulo modulo, @Param("ap") String aprovacao);

	long countByModuloAndExcluidoFalse(Modulo modulo);

	/** Mantém o vínculo "criado por" quando o usuário troca o e-mail no perfil. */
	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("update Registro r set r.criadoPorEmail = :novo where lower(r.criadoPorEmail) = lower(:antigo)")
	int trocarEmailDoCriador(@Param("antigo") String antigo, @Param("novo") String novo);
}
