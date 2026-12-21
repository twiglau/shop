-- Canal CDC 账号
-- Canal 1.1.7 的 MySQL 驱动只认 mysql_native_password
CREATE USER IF NOT EXISTS 'canal'@'%' IDENTIFIED WITH mysql_native_password BY 'Canal123321@';
-- SELECT：Canal 解析 ROW binlog 时需要查询表元数据（SHOW COLUMNS / SELECT table meta）
GRANT SELECT, REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'canal'@'%';
FLUSH PRIVILEGES;
