package dz.orsec.platform.cache;

import dz.orsec.core.Codec;
import dz.orsec.core.Domain.Operation;
import dz.orsec.core.Domain.State;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.List;

/** Snapshot and ordered offline queue storage. The caller owns synchronization. */
public final class SqliteCache {
 private SqliteCache() {}

 private static Connection connect(Path file) throws Exception {
  Files.createDirectories(file.getParent());
  Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file);
  try (Statement statement = connection.createStatement()) {
   statement.executeUpdate("CREATE TABLE IF NOT EXISTS snapshot(id INTEGER PRIMARY KEY CHECK(id=1),blob BLOB)");
   statement.executeUpdate("CREATE TABLE IF NOT EXISTS queue(op_id TEXT PRIMARY KEY,body BLOB,position INTEGER)");
  } catch (Exception error) {
   connection.close();
   throw error;
  }
  return connection;
 }

 /** Keep the existing state if the cache contains no snapshot; append in stored order. */
 public static State load(Path file, State fallback, List<Operation> pending) throws Exception {
  State remote = fallback;
  try (Connection connection = connect(file)) {
   try (Statement statement = connection.createStatement();
        ResultSet rows = statement.executeQuery("SELECT blob FROM snapshot WHERE id=1")) {
    if (rows.next()) remote = Codec.state(rows.getBytes(1));
   }
   try (Statement statement = connection.createStatement();
        ResultSet rows = statement.executeQuery("SELECT body FROM queue ORDER BY position")) {
    while (rows.next()) pending.add(Codec.operation(rows.getBytes(1)));
   }
  }
  return remote;
 }

 public static void save(Path file, State remote, List<Operation> pending) throws Exception {
  try (Connection connection = connect(file)) {
   connection.setAutoCommit(false);
   try (PreparedStatement statement = connection.prepareStatement("INSERT OR REPLACE INTO snapshot VALUES(1,?)")) {
    statement.setBytes(1, Codec.state(remote));
    statement.executeUpdate();
   }
   try (Statement statement = connection.createStatement()) { statement.executeUpdate("DELETE FROM queue"); }
   try (PreparedStatement statement = connection.prepareStatement("INSERT INTO queue VALUES(?,?,?)")) {
    int position = 0;
    for (Operation operation : pending) {
     statement.setString(1, operation.opId);
     statement.setBytes(2, Codec.operation(operation));
     statement.setInt(3, position++);
     statement.addBatch();
    }
    statement.executeBatch();
   }
   connection.commit();
  }
 }
}
