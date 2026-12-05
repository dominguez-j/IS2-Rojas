package com.discordia.bis.support;

import com.discordia.bis.application.port.out.TransactionManager;
import java.util.function.Supplier;

/**
 * Doble exclusivo de tests unitarios; las garantías de commit/rollback se prueban con PostgreSQL.
 */
public final class DirectTransactions implements TransactionManager {
  public <T> T transact(Supplier<T> work) {
    return work.get();
  }

  public void mutate(Runnable work) {
    work.run();
  }
}
