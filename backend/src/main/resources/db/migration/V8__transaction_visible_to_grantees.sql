-- architecture/25 §2.2. 작성자(부모)가 PRIVATE 거래를 공유받은 사람(can_view_all)에게도 전체 공개할지.
ALTER TABLE `transaction` ADD COLUMN visible_to_grantees TINYINT(1) NOT NULL DEFAULT 0;
