import bcrypt from "bcrypt";
import mongoose from "mongoose";
import { pathToFileURL } from "node:url";
import User from "../src/models/User.js";

const DEMO_PASSWORD = "DemoPass123!";
const DEMO_DATABASE = "shrimple_demo";
const DEMO_ACCOUNTS = [
    { username: "demo_linh", email: "demo1@shrimple.test", displayName: "Linh Demo" },
    { username: "demo_minh", email: "demo2@shrimple.test", displayName: "Minh Demo" },
    { username: "demo_an", email: "demo3@shrimple.test", displayName: "An Demo" }
];

export function validateDemoMongoUri(value = process.env.DEMO_MONGODB_URI || `mongodb://127.0.0.1:27017/${DEMO_DATABASE}`) {
    let uri;
    try {
        uri = new URL(value);
    } catch {
        throw new Error("Set a valid local MongoDB URI for the demo database.");
    }

    const localHosts = new Set(["localhost", "127.0.0.1", "[::1]"]);
    const database = decodeURIComponent(uri.pathname.replace(/^\/+/, ""));
    if (uri.protocol !== "mongodb:" || !localHosts.has(uri.hostname) || database !== DEMO_DATABASE) {
        throw new Error(`Demo seeding is restricted to local MongoDB database "${DEMO_DATABASE}".`);
    }
    return value;
}

export async function seedDemoUsers(value) {
    const uri = validateDemoMongoUri(value);
    await mongoose.connect(uri);
    try {
        const conflicts = await User.find({
            $or: DEMO_ACCOUNTS.flatMap(({ username, email }) => [{ username }, { email }])
        }).select("username email");
        if (conflicts.length > 0) {
            throw new Error("Demo usernames or emails already exist; no accounts were added.");
        }

        const password = await bcrypt.hash(DEMO_PASSWORD, 10);
        const users = await User.create(DEMO_ACCOUNTS.map((account) => ({
            ...account,
            password,
            isProfileComplete: true
        })));
        return users.map(({ username, email, displayName }) => ({ username, email, displayName }));
    } finally {
        await mongoose.disconnect();
    }
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
    seedDemoUsers().then((users) => {
        console.log("Created demo users in local MongoDB database shrimple_demo:");
        for (const user of users) {
            console.log(`${user.displayName}: ${user.username} (${user.email}) / ${DEMO_PASSWORD}`);
        }
    }).catch((error) => {
        console.error(error instanceof Error ? error.message : "Demo account seeding failed.");
        process.exitCode = 1;
    });
}
