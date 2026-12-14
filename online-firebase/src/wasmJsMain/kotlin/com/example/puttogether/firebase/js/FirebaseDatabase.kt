@file:JsModule("firebase/database")

package com.example.puttogether.firebase.js

import kotlin.js.Promise

external interface Database : JsAny

external interface Query : JsAny

external interface DatabaseReference : Query {
    val key: String?
}

external interface QueryConstraint : JsAny

external interface DataSnapshot : JsAny {
    val key: String?
    fun exists(): Boolean
    fun `val`(): JsAny?
}

external interface OnDisconnect : JsAny {
    fun remove(): Promise<JsAny?>
    fun cancel(): Promise<JsAny?>
}

external fun getDatabase(app: FirebaseApp, url: String?): Database

external fun connectDatabaseEmulator(db: Database, host: String, port: Int)

external fun goOnline(db: Database)

external fun goOffline(db: Database)

external fun ref(db: Database, path: String): DatabaseReference

external fun get(query: Query): Promise<DataSnapshot>

external fun set(ref: DatabaseReference, value: JsAny?): Promise<JsAny?>

external fun update(ref: DatabaseReference, values: JsAny): Promise<JsAny?>

external fun remove(ref: DatabaseReference): Promise<JsAny?>

/** A new child with a fresh, time-ordered key; nothing is written yet. */
external fun push(parent: DatabaseReference): DatabaseReference

external fun query(q: Query, constraint: QueryConstraint): Query

external fun orderByKey(): QueryConstraint

external fun onDisconnect(ref: DatabaseReference): OnDisconnect

/** Returns the function that detaches the listener. */
external fun onValue(q: Query, callback: (DataSnapshot) -> Unit, cancelCallback: (JsAny) -> Unit): JsAny

/** Returns the function that detaches the listener. */
external fun onChildAdded(q: Query, callback: (DataSnapshot, String?) -> Unit, cancelCallback: (JsAny) -> Unit): JsAny
