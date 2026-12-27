package pe.terandigital.barberia.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import pe.terandigital.barberia.model.EventoWhatsApp;

public interface EventoWhatsAppRepository extends JpaRepository<EventoWhatsApp, Long> {

    boolean existsByEventoId(String eventoId);
}
