CREATE TABLE order_status_history (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    from_status VARCHAR(20),
    to_status VARCHAR(20) NOT NULL,
    changed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_order_status_history_order_id ON order_status_history (order_id, changed_at);

-- Backfill: one entry per existing order so every order has a timeline.
INSERT INTO order_status_history (id, order_id, from_status, to_status, changed_at)
SELECT gen_random_uuid(), id, NULL, status, updated_at FROM orders;
