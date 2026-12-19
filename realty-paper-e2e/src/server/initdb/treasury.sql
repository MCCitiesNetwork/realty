-- Treasury and Business keep their data in a database of their own. Only the specs run with
-- -PeconomyDir use it; for the rest it stays empty.
CREATE DATABASE IF NOT EXISTS treasury;
