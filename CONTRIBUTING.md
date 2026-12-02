# Contributing
Branch from main; use feat/, fix/, docs/, test/ or hotfix/. Submit a PR; only Squash and merge.
Use Conventional Commits (e.g. `feat(db): add inventory schema`), one concern per commit.
Install Python, Lefthook and Gitleaks from their official releases, then run `lefthook install`.
Migration and consumer code belong in the same PR when both change. Never edit a released migration.
Run the tests in README and record real results in the PR. Security reports are private.
