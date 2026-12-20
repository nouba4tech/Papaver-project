-- Donnees initiales de demonstration pour Papaver-Pharma (idempotentes)

INSERT IGNORE INTO currencies (code, name, symbol, exchange_rate_to_base, decimal_places, is_active) VALUES
('XOF', 'Franc CFA BCEAO', 'FCFA', 1.000000, 0, 1),
('XAF', 'Franc CFA BEAC', 'FCFA', 1.000000, 0, 1),
('GNF', 'Franc Guineen', 'GNF', 14.200000, 0, 1),
('MAD', 'Dirham Marocain', 'MAD', 0.016500, 2, 1),
('DZD', 'Dinar Algerien', 'DA', 0.220000, 2, 1),
('TND', 'Dinar Tunisien', 'DT', 0.005100, 3, 1),
('CDF', 'Franc Congolais', 'FC', 4.600000, 0, 1),
('EUR', 'Euro', 'EUR', 0.001524, 2, 1),
('USD', 'Dollar US', '$', 0.001650, 2, 1);

INSERT IGNORE INTO pharmacy_settings (id, pharmacy_name, address, phone, tax_id, default_currency_code, receipt_footer) VALUES
(1, 'PHARMACIE PAPAVER - Dr NGUEYANOUBA K. IDDO', 'Qtier Ardep-Djoumal, Avenue Goukouni Weddeye', '63 52 16 49 - 30 39 30 27', 'Pharmacie Papaver', 'XAF', 'Prompt retablissement - Les medicaments ne sont ni repris ni echanges.');

INSERT IGNORE INTO suppliers (id, name, code, phone, email, city, address, payment_terms, active) VALUES
(1, 'Laborex Afrique', 'LAB-01', '+225 27 21 00 44 00', 'commandes@laborex.example', 'Abidjan', 'Zone Industrielle Vridi', '30 jours fin de mois', 1),
(2, 'Ubipharm Distribution', 'UBI-02', '+221 33 800 12 34', 'service@ubipharm.example', 'Dakar', 'Route de Rufisque', '45 jours', 1),
(3, 'COPHARMED Grossiste', 'COP-03', '+237 233 42 10 90', 'appro@copharmed.example', 'Douala', 'Bonaberi', 'Comptant / 15 jours', 1);

INSERT IGNORE INTO insurance_providers (id, name, code, default_coverage_percent, phone, email, active) VALUES
(1, 'MUGEF-CI (Mutuelle Generale)', 'MUGEF', 70.00, '+225 27 20 30 40 50', 'tierspayant@mugef.example', 1),
(2, 'IPM Sante Entreprises', 'IPM', 80.00, '+221 33 822 10 10', 'gestion@ipm.example', 1),
(3, 'Allianz Sante Afrique', 'ALLIANZ', 85.00, '+225 27 22 44 55 66', 'sinistres@allianz.example', 1),
(4, 'CNAM / Couverture Universelle', 'CNAM', 60.00, '+225 27 20 11 22 33', 'contact@cnam.example', 1);

INSERT IGNORE INTO storage_zones (code, name, color) VALUES
('A', 'Douleurs et fièvre', '#D9483B'),
('B', 'Paludisme', '#2E7D32'),
('C', 'Parasitologie', '#8D6E63'),
('D', 'Infectiologie', '#3949AB'),
('E', 'Digestion', '#EF8E00'),
('F', 'Rhume, toux et respiration', '#0288D1'),
('G', 'Cœur et tension', '#AD1457'),
('H', 'Diabète et hormones', '#6A1B9A'),
('I', 'Peau', '#C2703D'),
('J', 'Enfants et vitamines', '#00897B');

INSERT IGNORE INTO medications (id, barcode, commercial_name, dci, dosage, form, category, therapeutic_class, requires_prescription, purchase_price_base, selling_price_base, min_stock_threshold, active, zone_code, shelf_number) VALUES
(1, '3400930001011', 'Doliprane 1000 mg', 'Paracetamol', '1000 mg', 'Comprime', 'Antalgique', 'Analgesique / Antipyretique', 0, 950.00, 1450.00, 30, 1, 'A', 1),
(2, '3400930001028', 'Efferalgan 500 mg', 'Paracetamol', '500 mg', 'Comprime effervescent', 'Antalgique', 'Analgesique / Antipyretique', 0, 800.00, 1250.00, 20, 1, 'A', 2),
(3, '3400930002018', 'Coartem 20/120 mg', 'Artemether + Lumefantrine', '20 mg / 120 mg', 'Comprime', 'Antipaludeen', 'Antipaludique ACT', 1, 2100.00, 3200.00, 25, 1, 'B', 1),
(4, '3400930002025', 'Artefan 80/480 mg', 'Artemether + Lumefantrine', '80 mg / 480 mg', 'Comprime', 'Antipaludeen', 'Antipaludique ACT', 1, 1850.00, 2850.00, 20, 1, 'B', 2),
(5, '3400930003015', 'Augmentin 1g', 'Amoxicilline + Acide clavulanique', '1 g / 125 mg', 'Sachet', 'Antibiotique', 'Penicilline large spectre', 1, 3400.00, 5100.00, 15, 1, 'D', 1),
(6, '3400930003022', 'Clamoxyl 500 mg', 'Amoxicilline', '500 mg', 'Gelule', 'Antibiotique', 'Penicilline', 1, 1400.00, 2200.00, 20, 1, 'D', 2),
(7, '3400930004012', 'Amlor 5 mg', 'Amlodipine', '5 mg', 'Gelule', 'Cardiologie', 'Inhibiteur calcique', 1, 2600.00, 3900.00, 12, 1, 'G', 1),
(8, '3400930005019', 'SRO + Zinc Kit', 'Sels de rehydratation + Zinc', '20.5 g + 20 mg', 'Sachet', 'Pediatrie', 'Rehydratation orale', 0, 450.00, 750.00, 40, 1, 'J', 1),
(9, '3400930006016', 'Glucophage 850 mg', 'Metformine', '850 mg', 'Comprime', 'Diabetologie', 'Biguanide', 1, 1600.00, 2500.00, 15, 1, 'H', 1),
(10, '3400930007013', 'Ventoline 100 mcg', 'Salbutamol', '100 mcg/dose', 'Inhalateur', 'Pneumologie', 'Bronchodilatateur', 1, 2400.00, 3600.00, 10, 1, 'F', 1);

