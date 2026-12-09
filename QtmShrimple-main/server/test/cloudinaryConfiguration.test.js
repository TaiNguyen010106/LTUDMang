import assert from "node:assert/strict";
import { test } from "node:test";
import { v2 as cloudinary } from "cloudinary";
import { configureCloudinary } from "../src/utils/cloudinary.js";

test("Cloudinary configuration accepts CLOUDINARY_URL and separate credentials", () => {
    const keys = ["CLOUDINARY_URL", "CLOUDINARY_CLOUD_NAME", "CLOUDINARY_API_KEY", "CLOUDINARY_API_SECRET"];
    const original = Object.fromEntries(keys.map((key) => [key, process.env[key]]));

    try {
        process.env.CLOUDINARY_URL = "cloudinary://demo-key:demo-secret@demo-cloud";
        delete process.env.CLOUDINARY_CLOUD_NAME;
        delete process.env.CLOUDINARY_API_KEY;
        delete process.env.CLOUDINARY_API_SECRET;
        configureCloudinary();

        let config = cloudinary.config();
        assert.equal(config.cloud_name, "demo-cloud");
        assert.equal(config.api_key, "demo-key");
        assert.equal(config.api_secret, "demo-secret");

        delete process.env.CLOUDINARY_URL;
        process.env.CLOUDINARY_CLOUD_NAME = "separate-cloud";
        process.env.CLOUDINARY_API_KEY = "separate-key";
        process.env.CLOUDINARY_API_SECRET = "separate-secret";
        configureCloudinary();

        config = cloudinary.config();
        assert.equal(config.cloud_name, "separate-cloud");
        assert.equal(config.api_key, "separate-key");
        assert.equal(config.api_secret, "separate-secret");
    } finally {
        for (const key of keys) {
            if (original[key] === undefined) delete process.env[key];
            else process.env[key] = original[key];
        }
        configureCloudinary();
    }
});
