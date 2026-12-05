# GitHub Pages Deployment Instructions

The `/web` directory is a zero-build static PWA using relative (`./`) paths, making it directly compatible with GitHub Pages project sites (`https://<username>.github.io/<repo>/`).

## Automatic Deployment (Included Workflow)

1. Push this repository to GitHub with `main` as the default branch.
2. In your GitHub repository, open **Settings → Pages**.
3. Under **Build and deployment → Source**, select **GitHub Actions**.
4. Any push to `main` touching `web/**` automatically triggers `.github/workflows/pages.yml` and publishes `/web`.

## Local Preview

You can preview `/web` locally with any static HTTP server:
```bash
cd web
python3 -m http.server 8080
```
Then open `http://localhost:8080`.
