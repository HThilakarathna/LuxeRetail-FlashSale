INSERT INTO products (id, name, price)
VALUES
    (1, 'Wireless Headphones', 4500.00),
    (2, 'Smart Watch', 8500.00),
    (3, 'Bluetooth Speaker', 3500.00)
ON CONFLICT (id) DO NOTHING;
