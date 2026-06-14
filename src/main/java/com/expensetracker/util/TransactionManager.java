package com.expensetracker.util;

import com.expensetracker.exception.DatabaseException;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Wraps the JDBC transaction boilerplate so calling code can focus on the
 * actual work. Usage:
 * <pre>
 *     TransactionManager.run(conn -> {
 *         expenseDAO.insert(conn, expense);
 *         budgetDAO.deductFromBalance(conn, userId, amount);
 *     });
 * </pre>
 * If the lambda throws, the transaction is rolled back. Otherwise it is
 * committed. Either way the Connection is returned to the pool.
 *
 * Why a functional interface instead of explicit begin/commit calls?
 *   - You cannot forget to rollback on exception.
 *   - You cannot accidentally leak a connection.
 *   - The "transaction boundary" is visually obvious to anyone reading the code.
 */
public final class TransactionManager {

    private TransactionManager() {
    }

    @FunctionalInterface
    public interface TxBlock {
        void execute(Connection conn) throws SQLException, DatabaseException;
    }

    @FunctionalInterface
    public interface TxResult<T> {
        T execute(Connection conn) throws SQLException, DatabaseException;
    }

    public static void run(TxBlock block) throws DatabaseException {
        runReturning(conn -> { block.execute(conn); return null; });
    }

    public static <T> T runReturning(TxResult<T> block) throws DatabaseException {
        Connection conn = null;
        try {
            conn = DBConnection.getConnection();
            conn.setAutoCommit(false);

            T result = block.execute(conn);

            conn.commit();
            return result;

        } catch (SQLException | DatabaseException ex) {
            rollbackQuietly(conn);
            throw new DatabaseException("Transaction failed: " + ex.getMessage(), ex);
        } finally {
            restoreAndClose(conn);
        }
    }

    private static void rollbackQuietly(Connection conn) {
        if (conn == null) return;
        try {
            conn.rollback();
        } catch (SQLException ignored) {
            // we are already on the error path; swallowing keeps the
            // original exception visible to the caller
        }
    }

    private static void restoreAndClose(Connection conn) {
        if (conn == null) return;
        try {
            conn.setAutoCommit(true);   // important: pool may reuse this conn
        } catch (SQLException ignored) {
        }
        try {
            conn.close();               // returns to pool
        } catch (SQLException ignored) {
        }
    }
}
