CREATE TABLE prices (
    symbol     text        NOT NULL,
    price      numeric     NOT NULL CHECK (price > 0),
    fetched_at timestamptz NOT NULL,
    PRIMARY KEY (symbol, fetched_at)
);
