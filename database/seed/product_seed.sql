INSERT INTO products (id, name, price, category, description, image_url)
VALUES
    (1, 'Wireless Headphones', 4500.00, 'Audio', 'Over-ear active noise-cancelling headphones with 40mm custom acoustic drivers, spatial audio calibration, and 38-hour battery endurance.', '/products/headphones.svg'),
    (2, 'Smart Watch', 8500.00, 'Wearables', 'Precision brushed-titanium smartwatch featuring sapphire crystal AMOLED display, dual-frequency GPS, heart-rate variability tracking, and 7-day battery.', '/products/smartwatch.svg'),
    (3, 'Bluetooth Speaker', 3500.00, 'Audio', '360-degree room-filling portable acoustic speaker wrapped in woven acoustic fabric with IP67 water protection and deep passive bass radiators.', '/products/speaker.svg'),
    (4, 'ANC Studio Earbuds Pro', 6200.00, 'Audio', 'True wireless studio monitors with adaptive transparency mode, lossless low-latency codec support, and wireless charging Aluminium case.', '/products/earbuds.svg'),
    (5, 'Tactile Mechanical Keyboard', 11900.00, 'Accessories', 'CNC-machined anodized aluminium 75% wireless keyboard with hot-swappable gasket mount switches and per-key warm white backlighting.', '/products/keyboard.svg'),
    (6, '4K OLED Portable Display', 28500.00, 'Displays', 'Ultra-slim 15.6-inch 4K OLED reference monitor with 100% DCI-P3 colour accuracy, single-cable USB-C power/video, and magnetic kickstand.', '/products/display.svg'),
    (7, 'MagSafe Titanium Power Bank', 4900.00, 'Power', '10,000mAh airline-safe magnetic wireless fast charger with precision LED charge indicator and dual-way 30W USB-C Power Delivery.', '/products/powerbank.svg'),
    (8, 'USB-C Condenser Microphone', 9400.00, 'Audio', 'Broadcast-grade cardioid condenser microphone with built-in 24-bit/96kHz DSP preamp, zero-latency headphone monitoring, and shock mount.', '/products/microphone.svg')
    (9, 'Leather Laptop Sleeve', 5200.00, 'Accessories', 'Slim full-grain leather sleeve with microfiber lining and magnetic closure for 14-inch laptops.', '/products/keyboard.svg'),
    (10, 'USB-C GaN Charger 100W', 4800.00, 'Power', 'Compact 3-port GaN fast charger supporting 100W laptop delivery with thermal protection.', '/products/powerbank.svg')
ON CONFLICT (id) DO UPDATE SET
    category = EXCLUDED.category,
    description = EXCLUDED.description,
    image_url = EXCLUDED.image_url;
