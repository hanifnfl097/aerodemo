package com.aerodemo.roster.persistence.common;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Flushes on demand and raises an entity's version right away. The bump is needed when only an
 * inverse collection changed (pairing legs), which Hibernate does not count as a change of the
 * owning row, yet clients holding the old ETag must get VERSION_CONFLICT. A {@code @Repository} so
 * constraint errors of the flush arrive as Spring's {@code DataIntegrityViolationException}.
 */
@Repository
public class VersionBumper {

  @PersistenceContext private EntityManager entityManager;

  /** Increments the version unless the pending flush already did. Flushes first. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void bumpUnlessChanged(VersionedEntity entity, long versionBefore) {
    entityManager.flush();
    if (entity.getVersion() == versionBefore) {
      entityManager.lock(entity, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
    }
  }

  /** Writes pending changes now, so constraint errors surface at a known point. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void flush() {
    entityManager.flush();
  }
}
