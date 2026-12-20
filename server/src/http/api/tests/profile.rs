use super::{Client, PASSWORD, TestServer};
use axum::body::Body;
use axum::http::{Method, Request, StatusCode, header};
use sqlx::SqlitePool;

const NEW_PASSWORD: &str = "a-new-password";
const PASSWORD_URI: &str = "/ui/settings/password";

fn password_form(current: &str, new: &str) -> String {
    format!("current_password={current}&new_password={new}&confirm_password={new}")
}

async fn login_status(server: &TestServer, user_id: &str, password: &str) -> StatusCode {
    server
        .send(
            Request::post("/api/login")
                .header(header::CONTENT_TYPE, "application/x-www-form-urlencoded")
                .body(Body::from(format!("user_id={user_id}&password={password}")))
                .unwrap(),
        )
        .await
        .status
}

#[sqlx::test]
async fn test_change_password_validation(pool: SqlitePool) {
    let server = TestServer::new(pool).await;
    let alice = server.login("alice").await;

    for (current, new, status, message) in [
        (
            "wrong",
            NEW_PASSWORD,
            StatusCode::UNPROCESSABLE_ENTITY,
            "Current password is incorrect",
        ),
        (
            PASSWORD,
            "short",
            StatusCode::UNPROCESSABLE_ENTITY,
            "Password must be at least 8 characters",
        ),
        (
            PASSWORD,
            "p%C3%A4ssw%C3%B6r",
            StatusCode::UNPROCESSABLE_ENTITY,
            "Password must be at least 8 characters",
        ),
    ] {
        let response = alice
            .form(Method::POST, PASSWORD_URI, &password_form(current, new))
            .await;
        assert_eq!(response.status, status, "{current} {new}");
        assert!(response.text().contains(message), "{current} {new}");
    }

    assert_eq!(
        login_status(&server, "alice", PASSWORD).await,
        StatusCode::OK
    );

    let anonymous = server.anonymous();
    anonymous
        .form(
            Method::POST,
            PASSWORD_URI,
            &password_form(PASSWORD, NEW_PASSWORD),
        )
        .await
        .assert_status(StatusCode::UNAUTHORIZED);
}

#[sqlx::test]
async fn test_change_password(pool: SqlitePool) {
    let server = TestServer::new(pool).await;
    let alice = server.login("alice").await;
    let other_session = server.login("alice").await;
    let bob = server.login("bob").await;

    let response = alice
        .form(
            Method::POST,
            PASSWORD_URI,
            &password_form(PASSWORD, NEW_PASSWORD),
        )
        .await
        .assert_status(StatusCode::OK);

    let cookie = response.header(header::SET_COOKIE).split(';').next();
    let renewed = Client {
        server: &server,
        cookie: cookie.unwrap().to_string(),
    };
    renewed
        .get("/api/profile")
        .await
        .assert_status(StatusCode::OK);
    other_session
        .get("/api/profile")
        .await
        .assert_status(StatusCode::UNAUTHORIZED);
    bob.get("/api/profile").await.assert_status(StatusCode::OK);

    assert_eq!(
        login_status(&server, "alice", PASSWORD).await,
        StatusCode::UNAUTHORIZED
    );
    assert_eq!(
        login_status(&server, "alice", NEW_PASSWORD).await,
        StatusCode::OK
    );
}
