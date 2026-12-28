CREATE TABLE dark_stores (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    address VARCHAR(300) NOT NULL,
    lat DOUBLE PRECISION NOT NULL,
    lng DOUBLE PRECISION NOT NULL,
    radius_m INT NOT NULL DEFAULT 3000,
    open BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE store_stock (
    store_id BIGINT NOT NULL REFERENCES dark_stores (id),
    product_id UUID NOT NULL REFERENCES products (id),
    available_qty INT NOT NULL CHECK (available_qty >= 0),
    low_stock_threshold INT NOT NULL DEFAULT 5,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (store_id, product_id)
);

INSERT INTO dark_stores (name, address, lat, lng)
VALUES ('Main Store', 'MG Road, Pune', 18.5167, 73.8789);