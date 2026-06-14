package com.expensetracker.util;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

/**
 * One-off sanity check. Run this to confirm Java can actually reach SQL Server
 * and read from the ExpenseTrackerDB. Delete this class once everything works
 * if you don't want it lying around.
 */
public class ConnectionTest {

    public static void main(String[] args) {
        try (Connection conn = DBConnection.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(
                     "SELECT COUNT(*) AS total FROM dbo.Categories")) {

            System.out.println("Connected to: " + conn.getCatalog());

            if (rs.next()) {
                System.out.println("Categories table row count: " + rs.getInt("total"));
            }

            System.out.println("DB connection is working.");

        } catch (Exception e) {
            System.err.println("Connection failed:");
            e.printStackTrace();
        }
    }
}
