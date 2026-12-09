import assert from "node:assert/strict";
import { test } from "node:test";
import { validateDemoMongoUri } from "../scripts/seed-demo-users.js";

test("demo seeding only accepts the dedicated local demo database", () => {
    assert.equal(
        validateDemoMongoUri("mongodb://127.0.0.1:27017/shrimple_demo"),
        "mongodb://127.0.0.1:27017/shrimple_demo"
    );
    assert.throws(() => validateDemoMongoUri("mongodb://db.example.com:27017/shrimple_demo"), /restricted to local MongoDB/);
    assert.throws(() => validateDemoMongoUri("mongodb://127.0.0.1:27017/shrimple"), /restricted to local MongoDB/);
});
