INSERT INTO sources (name, url, scrape_frequency, is_active) VALUES
    ('unstop',           'https://unstop.com',                24, TRUE),
    ('internshala',      'https://internshala.com',           24, TRUE),
    ('hackernews',       'https://news.ycombinator.com',      24, TRUE),
    ('reddit',           'https://www.reddit.com',             24, TRUE),
    ('company_careers',  'https://various-company-pages',     24, TRUE),
    ('rss_blogs',        'https://various-engineering-blogs', 24, TRUE),
    ('linkedin',         'https://www.linkedin.com/jobs',      24, TRUE),
    ('naukri',           'https://www.naukri.com',             24, TRUE),
    ('indeed',           'https://in.indeed.com',              24, TRUE),
    ('wellfound',        'https://wellfound.com/jobs',         24, TRUE),
    ('remoteok',         'https://remoteok.com',               12, TRUE),
    ('arbeitnow',        'https://arbeitnow.com',               12, TRUE),
    ('weworkremotely',   'https://weworkremotely.com',          12, TRUE)
ON CONFLICT (name) DO NOTHING;
