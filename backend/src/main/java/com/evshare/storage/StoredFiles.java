package com.evshare.storage;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Keeps stored files in step with the database transaction that references them: a file
 * written during a transaction is removed again if the transaction rolls back, and a file that
 * is no longer referenced is deleted only once the transaction has committed.
 */
public final class StoredFiles {

    private StoredFiles() {
    }

    /** Saves the file and removes it again if the current transaction does not commit. */
    public static void saveUntilRollback(FileStorage storage, String key, byte[] content) {
        storage.save(key, content);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        storage.delete(key);
                    }
                }
            });
        }
    }

    /** Deletes the file after the current transaction commits (at once without a transaction). */
    public static void deleteAfterCommit(FileStorage storage, String key) {
        if (key == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    storage.delete(key);
                }
            });
        } else {
            storage.delete(key);
        }
    }
}
