package code.filipesz.docshelper.repositories;

import code.filipesz.docshelper.dto.NoteDocument.NoteMode;
import code.filipesz.docshelper.entities.Note;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NoteRepository extends JpaRepository<Note, UUID> {
    List<NoteListItem> findAllByOrderByUpdatedAtDesc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select note from Note note where note.id = :id")
    Optional<Note> findForUpdate(@Param("id") UUID id);

    interface NoteListItem {
        UUID getId();
        String getTitle();
        NoteMode getMode();
    }
}
