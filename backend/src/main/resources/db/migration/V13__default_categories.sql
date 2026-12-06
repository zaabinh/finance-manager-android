
CREATE TABLE fintrack.default_categories (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    name VARCHAR(100) NOT NULL,

    category_type TEXT NOT NULL
        CHECK (category_type IN ('EXPENSE', 'INCOME')),

    icon_key VARCHAR(80) NOT NULL,

    color_hex CHAR(7),

    sort_order INTEGER NOT NULL DEFAULT 0,

    archived_at TIMESTAMPTZ,

    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT ck_default_categories_name
        CHECK (btrim(name) <> ''),

    CONSTRAINT ck_default_categories_color
        CHECK (
            color_hex IS NULL
            OR color_hex ~ '^#[0-9A-Fa-f]{6}$'
        ),

    CONSTRAINT ck_default_categories_sort_order
        CHECK (sort_order >= 0)
);

CREATE UNIQUE INDEX ux_default_categories_type_name_active
    ON fintrack.default_categories (
        category_type,
        lower(name)
    )
    WHERE archived_at IS NULL;

CREATE INDEX ix_default_categories_active_order
    ON fintrack.default_categories (
        sort_order,
        id
    )
    WHERE archived_at IS NULL;

INSERT INTO fintrack.default_categories (
    name,
    category_type,
    icon_key,
    color_hex,
    sort_order
)
VALUES
    ('Ăn uống', 'EXPENSE', 'coffee', NULL, 0),
    ('Đi lại', 'EXPENSE', 'car', NULL, 1),
    ('Mua sắm', 'EXPENSE', 'shopping_bag', NULL, 2),
    ('Hóa đơn', 'EXPENSE', 'receipt', NULL, 3),
    ('Khác', 'EXPENSE', 'more_horiz', NULL, 4),
    ('Lương', 'INCOME', 'briefcase', NULL, 5),
    ('Thưởng', 'INCOME', 'gift', NULL, 6),
    ('Thu nhập khác', 'INCOME', 'more_horiz', NULL, 7);
