ALTER TABLE laslog.announcement_revisions
    ADD COLUMN search_summary text CHECK (char_length(search_summary) <= 240);
