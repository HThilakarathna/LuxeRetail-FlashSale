INSERT INTO inventory (product_id, available_stock)
VALUES
    (1, 100),
    (2, 50),
    (3, 75),
    (4, 34),
    (5, 12),
    (6, 7),
    (7, 45),
    (8, 9),  
    (9, 25),
    (10, 40)
    
ON CONFLICT (product_id) DO NOTHING;
