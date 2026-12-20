package com.papaver.pharma.backup;

import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DatabaseBackupTest {

    @Test
    void splitsOutsideTextsAndCommentsOnly() {
        String tricky = "INSERT INTO t VALUES (" + DatabaseBackup.quote("l'eau; -- \\ fin\n\"x\"") + ")";
        assertEquals(List.of("SET NAMES utf8mb4", tricky, "DROP TABLE `a;b`"),
                DatabaseBackup.split("-- titre; ignore\nSET NAMES utf8mb4;\n/* ; */" + tricky + ";\n# fin;\nDROP TABLE `a;b`;"));
    }

    @Test
    void acceptsUsualDumpsButRefusesAnythingElse() throws SQLException {
        assertEquals(3, DatabaseBackup.checkedStatements("""
                /*!40101 SET NAMES utf8 */;
                CREATE DATABASE x; USE x;
                DROP TABLE IF EXISTS `users`;
                CREATE TABLE `users` (id INT);
                LOCK TABLES `users` WRITE;
                INSERT INTO `users` VALUES (1);
                UNLOCK TABLES;
                """).size());
        for (String bad : List.of("DROP DATABASE papaver_pharma", "DELETE FROM users", "GRANT ALL ON *.* TO x",
                "INSERT INTO mysql.user VALUES (1)", "INSERT INTO `mysql`.`user` VALUES (1)", "DROP TABLE a, mysql.user",
                "CREATE USER x", "SET GLOBAL general_log = 1", "bonjour", "")) {
            assertThrows(SQLException.class, () -> DatabaseBackup.checkedStatements(bad), bad);
        }
    }
}
