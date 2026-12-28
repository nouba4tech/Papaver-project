-- Schema MySQL 8+ pour IddoPharm

CREATE TABLE IF NOT EXISTS currencies (
    code VARCHAR(10) PRIMARY KEY,
    name VARCHAR(80) NOT NULL,
    symbol VARCHAR(16) NOT NULL,
    exchange_rate_to_base DECIMAL(18, 6) NOT NULL DEFAULT 1.000000,
    decimal_places INT NOT NULL DEFAULT 0,
    is_active TINYINT(1) NOT NULL DEFAULT 1
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS pharmacy_settings (
    id INT PRIMARY KEY,
    pharmacy_name VARCHAR(150) NOT NULL,
    address VARCHAR(255) NULL,
    phone VARCHAR(60) NULL,
    tax_id VARCHAR(80) NULL,
    default_currency_code VARCHAR(10) NOT NULL,
    receipt_footer VARCHAR(255) NULL,
    stock_alert_threshold INT NOT NULL DEFAULT 5,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_settings_currency FOREIGN KEY (default_currency_code) REFERENCES currencies(code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(60) NOT NULL UNIQUE,
    full_name VARCHAR(120) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role ENUM('ADMIN', 'PHARMACIEN', 'CAISSIER', 'GESTIONNAIRE_STOCK', 'CONSULTATION') NOT NULL,
    active TINYINT(1) NOT NULL DEFAULT 1,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Recuperation du mot de passe administrateur : e-mail et numero de CNI haches, photo de la CNI
CREATE TABLE IF NOT EXISTS admin_recovery (
    user_id BIGINT PRIMARY KEY,
    email_hash VARCHAR(255) NOT NULL,
    id_number_hash VARCHAR(255) NOT NULL,
    id_photo MEDIUMBLOB NOT NULL,
    last_recovery_photo MEDIUMBLOB NULL,
    failed_attempts INT NOT NULL DEFAULT 0,
    locked_until BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_recovery_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS suppliers (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(140) NOT NULL,
    code VARCHAR(40) NOT NULL UNIQUE,
    phone VARCHAR(60) NULL,
    email VARCHAR(120) NULL,
    city VARCHAR(80) NULL,
    address VARCHAR(255) NULL,
    payment_terms VARCHAR(100) NULL,
    active TINYINT(1) NOT NULL DEFAULT 1,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS insurance_providers (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(140) NOT NULL,
    code VARCHAR(40) NOT NULL UNIQUE,
    default_coverage_percent DECIMAL(5, 2) NOT NULL DEFAULT 80.00,
    phone VARCHAR(60) NULL,
    email VARCHAR(120) NULL,
    active TINYINT(1) NOT NULL DEFAULT 1,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS patients (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    full_name VARCHAR(140) NOT NULL,
    phone VARCHAR(60) NULL,
    insurance_provider_id BIGINT NULL,
    policy_number VARCHAR(80) NULL,
    coverage_override_percent DECIMAL(5, 2) NULL,
    notes VARCHAR(255) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_patient_insurance FOREIGN KEY (insurance_provider_id) REFERENCES insurance_providers(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS medications (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    barcode VARCHAR(64) NULL UNIQUE,
    commercial_name VARCHAR(160) NOT NULL,
    dci VARCHAR(160) NOT NULL,
    dosage VARCHAR(80) NULL,
    form VARCHAR(80) NULL,
    category VARCHAR(80) NULL,
    therapeutic_class VARCHAR(100) NULL,
    requires_prescription TINYINT(1) NOT NULL DEFAULT 0,
    purchase_price_base DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    selling_price_base DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    min_stock_threshold INT NOT NULL DEFAULT 10,
    active TINYINT(1) NOT NULL DEFAULT 1,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_med_name (commercial_name),
    INDEX idx_med_dci (dci)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Emplacements dans l'officine : une lettre par zone, completee du numero de casier (ex. A-03)
CREATE TABLE IF NOT EXISTS storage_zones (
    code VARCHAR(4) PRIMARY KEY,
    name VARCHAR(80) NOT NULL,
    color VARCHAR(7) NOT NULL DEFAULT '#00809A'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Photos a part pour ne pas alourdir les recherches dans le catalogue
CREATE TABLE IF NOT EXISTS medication_images (
    medication_id BIGINT PRIMARY KEY,
    image MEDIUMBLOB NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_image_med FOREIGN KEY (medication_id) REFERENCES medications(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS stock_batches (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    medication_id BIGINT NOT NULL,
    supplier_id BIGINT NULL,
    batch_number VARCHAR(80) NOT NULL,
    auth_verification_code VARCHAR(100) NULL,
    auth_status ENUM('VERIFIE', 'A_VERIFIER', 'SUSPECT') NOT NULL DEFAULT 'A_VERIFIER',
    expiry_date DATE NOT NULL,
    initial_quantity INT NOT NULL,
    quantity_remaining INT NOT NULL,
    unit_cost_base DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    received_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_batch_med FOREIGN KEY (medication_id) REFERENCES medications(id) ON DELETE CASCADE,
    CONSTRAINT fk_batch_supplier FOREIGN KEY (supplier_id) REFERENCES suppliers(id) ON DELETE SET NULL,
    INDEX idx_batch_fefo (medication_id, expiry_date, quantity_remaining)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS purchase_orders (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_number VARCHAR(60) NOT NULL UNIQUE,
    supplier_id BIGINT NOT NULL,
    user_id BIGINT NULL,
    status ENUM('BROUILLON', 'ENVOYEE', 'RECUE', 'ANNULEE') NOT NULL DEFAULT 'ENVOYEE',
    total_cost_base DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    notes VARCHAR(255) NULL,
    ordered_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    received_at TIMESTAMP NULL,
    CONSTRAINT fk_po_supplier FOREIGN KEY (supplier_id) REFERENCES suppliers(id),
    CONSTRAINT fk_po_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS purchase_order_items (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    purchase_order_id BIGINT NOT NULL,
    medication_id BIGINT NOT NULL,
    quantity_ordered INT NOT NULL,
    quantity_received INT NOT NULL DEFAULT 0,
    unit_cost_base DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    batch_number VARCHAR(80) NULL,
    expiry_date DATE NULL,
    CONSTRAINT fk_poi_order FOREIGN KEY (purchase_order_id) REFERENCES purchase_orders(id) ON DELETE CASCADE,
    CONSTRAINT fk_poi_med FOREIGN KEY (medication_id) REFERENCES medications(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS sales (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    receipt_number VARCHAR(60) NOT NULL UNIQUE,
    client_tx_uuid VARCHAR(64) NULL UNIQUE,
    user_id BIGINT NULL,
    patient_id BIGINT NULL,
    insurance_provider_id BIGINT NULL,
    currency_code VARCHAR(10) NOT NULL,
    exchange_rate_used DECIMAL(18, 6) NOT NULL DEFAULT 1.000000,
    subtotal_base DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    discount_base DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    insurance_covered_base DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    patient_due_base DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    amount_paid_base DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    change_due_base DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    payment_method ENUM('ESPECES', 'MOBILE_MONEY', 'CARTE', 'TIERS_PAYANT', 'MIXTE') NOT NULL,
    mobile_money_operator VARCHAR(50) NULL,
    payment_reference VARCHAR(100) NULL,
    status ENUM('VALIDEE', 'ANNULEE') NOT NULL DEFAULT 'VALIDEE',
    synced_from_offline TINYINT(1) NOT NULL DEFAULT 0,
    sold_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_sale_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT fk_sale_patient FOREIGN KEY (patient_id) REFERENCES patients(id) ON DELETE SET NULL,
    CONSTRAINT fk_sale_insurance FOREIGN KEY (insurance_provider_id) REFERENCES insurance_providers(id) ON DELETE SET NULL,
    CONSTRAINT fk_sale_currency FOREIGN KEY (currency_code) REFERENCES currencies(code),
    INDEX idx_sales_sold_at (sold_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS sale_items (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    sale_id BIGINT NOT NULL,
    medication_id BIGINT NOT NULL,
    batch_id BIGINT NULL,
    medication_name_snapshot VARCHAR(160) NOT NULL,
    batch_number_snapshot VARCHAR(80) NULL,
    quantity INT NOT NULL,
    unit_price_base DECIMAL(14, 2) NOT NULL,
    line_total_base DECIMAL(14, 2) NOT NULL,
    CONSTRAINT fk_si_sale FOREIGN KEY (sale_id) REFERENCES sales(id) ON DELETE CASCADE,
    CONSTRAINT fk_si_med FOREIGN KEY (medication_id) REFERENCES medications(id),
    CONSTRAINT fk_si_batch FOREIGN KEY (batch_id) REFERENCES stock_batches(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS audit_logs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NULL,
    username VARCHAR(60) NOT NULL,
    action VARCHAR(80) NOT NULL,
    entity_type VARCHAR(60) NOT NULL,
    entity_id VARCHAR(60) NULL,
    details VARCHAR(500) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_audit_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ===== Caisse : ouverture / cloture (sessions de caisse) =====
CREATE TABLE IF NOT EXISTS cash_sessions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    register_name VARCHAR(40) NOT NULL DEFAULT 'Caisse 1',
    user_id BIGINT NULL,
    opened_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    opening_float_base DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    closed_at TIMESTAMP NULL,
    closed_by_user_id BIGINT NULL,
    expected_cash_base DECIMAL(14, 2) NULL,
    counted_cash_base DECIMAL(14, 2) NULL,
    difference_base DECIMAL(14, 2) NULL,
    notes VARCHAR(255) NULL,
    status ENUM('OUVERTE', 'CLOTUREE') NOT NULL DEFAULT 'OUVERTE',
    CONSTRAINT fk_cash_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT fk_cash_closer FOREIGN KEY (closed_by_user_id) REFERENCES users(id) ON DELETE SET NULL,
    INDEX idx_cash_status (status, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ===== Facturation tiers-payant : bordereaux assureurs & remboursements =====
CREATE TABLE IF NOT EXISTS insurance_claims (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    claim_number VARCHAR(60) NOT NULL UNIQUE,
    insurance_provider_id BIGINT NOT NULL,
    period_start DATE NOT NULL,
    period_end DATE NOT NULL,
    sales_count INT NOT NULL DEFAULT 0,
    total_claimed_base DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    total_paid_base DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    status ENUM('EMIS', 'PAYE_PARTIEL', 'PAYE') NOT NULL DEFAULT 'EMIS',
    notes VARCHAR(255) NULL,
    created_by_user_id BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_claim_ins FOREIGN KEY (insurance_provider_id) REFERENCES insurance_providers(id),
    CONSTRAINT fk_claim_user FOREIGN KEY (created_by_user_id) REFERENCES users(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS insurance_payments (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    claim_id BIGINT NOT NULL,
    amount_base DECIMAL(14, 2) NOT NULL,
    paid_on DATE NOT NULL,
    reference VARCHAR(100) NULL,
    user_id BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_inspay_claim FOREIGN KEY (claim_id) REFERENCES insurance_claims(id) ON DELETE CASCADE,
    CONSTRAINT fk_inspay_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ===== Inventaire physique & ajustements de stock =====
CREATE TABLE IF NOT EXISTS stock_adjustments (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    batch_id BIGINT NOT NULL,
    medication_id BIGINT NOT NULL,
    user_id BIGINT NULL,
    inventory_ref VARCHAR(60) NULL,
    quantity_before INT NOT NULL,
    quantity_after INT NOT NULL,
    difference INT NOT NULL,
    value_difference_base DECIMAL(14, 2) NOT NULL DEFAULT 0.00,
    reason VARCHAR(60) NOT NULL,
    notes VARCHAR(255) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_adj_batch FOREIGN KEY (batch_id) REFERENCES stock_batches(id) ON DELETE CASCADE,
    CONSTRAINT fk_adj_med FOREIGN KEY (medication_id) REFERENCES medications(id) ON DELETE CASCADE,
    CONSTRAINT fk_adj_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE SET NULL,
    INDEX idx_adj_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
