# Testing

The project currently contains tests for both backend and frontend side.

## Backend tests

The backend uses **JUnit** together with Spring Boots testing support and Mockito
The tests are located in backend/reddit-api/src/test/ and therefore the reddit api has its own test suite

Currently, there are several things that get tested

- Post creation and retrieval logic
- Post cursor encoding and decoding
- Post and image mapping
- Voting logic
- Image upload and storage logic
- Image format detection
- Image validation
- WebSocket: clients cannot send messages, event broadcasting
- Error handling (`GlobalExceptionHandler`)

You can find the test in their corresponding test classes. The service tests use Mockito to isolate the service.

- PostServiceTest
- PostImageServiceTest
- VoteServiceTest
- PostCursorCodecTest
- PostMapperTest
- PostImageMapperTest
- ImageSnifferTest
- PostImageValidatorTest
- WebsocketConfigTest
- PostEventBroadcasterTest
- GlobalExceptionHandlerTest

### Running backend tests

The reddit api's Gradle config explicitly runs the above tests with JUnit
To run them yourself execute

````Bash
./gradlew test
````

inside the reddit api directory (/backend/reddit-api)

## Frontend tests

Here we use Angulars testing infrastructure with Vitest.
This is located at /frontend/reddit-app/src/app/app.spec.ts and tests the successful creation of the app component and that the signup and login buttons are displayed to a non-loged-in user

### Running frontend tests

from root execute

````bash
cd frontend/reddit-app
npm install
npm test
````

## Code quality

Backend code uses Checkstyle for code-style validation and is configured to allow zero warnings.
you can run them inside the reddit-api folder with

````Bash
./gradlew check
````

Frontend is using ESLint. To trigger it execute inside the frontend/reddit-app folder:

````Bash
npm run lint
````


