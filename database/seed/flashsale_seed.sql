BEGIN;

INSERT INTO public.flash_sales
    (sale_id, sale_name, start_time, end_time)
VALUES
    (1, 'LuxeRetail Global Flash Sale',
    CURRENT_TIMESTAMP - INTERVAL '15 minutes',
    CURRENT_TIMESTAMP + INTERVAL '24 hours')
ON CONFLICT (sale_id) DO NOTHING;

INSERT INTO public.sale_offers
    (sale_id, product_id, discount_percentage,
     original_price, sale_price)
VALUES
    (1, 1, 20, 4500.00, 3600.00),
    (1, 2, 15, 8500.00, 7225.00),
    (1, 3, 10, 3500.00, 3150.00),
    (1, 4, 25, 6200.00, 4650.00),
    (1, 6, 18, 28500.00, 23370.00)
ON CONFLICT (sale_id, product_id) DO NOTHING;

COMMIT;
