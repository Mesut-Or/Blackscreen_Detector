The program uses JavaCV to receive a UDP stream and analyze the video for black screens and frozen frames.
It warns the user if the stream remains on a black screen for a certain period of time or if there is an error in the stream.

## Web app

Build and run locally:

```bash
./mvnw package
java -jar target/blackscreen6-1.0-SNAPSHOT-shaded.jar
```

Open `http://localhost:8080`.

The web UI provides:

- stream start and stop controls
- UDP stream URL and black intensity threshold inputs
- live runtime status
- a test email form

## Container

Run with Docker Compose:

```bash
docker compose up --build
```

Open `http://localhost:8080`.

You can change the web port inside the container with the `PORT` environment variable.
