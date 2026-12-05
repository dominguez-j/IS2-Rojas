-- Conserva el motivo del ban vigente para exponerlo en ServerBanResponse.
ALTER TABLE server_bans
    ADD COLUMN reason VARCHAR(280);
