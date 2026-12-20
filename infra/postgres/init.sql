-- One database per service (ADR 001). Tables come later, from each service's Flyway migrations.
CREATE DATABASE orders_db;
CREATE DATABASE inventory_db;
CREATE DATABASE payment_db;
CREATE DATABASE delivery_db;
