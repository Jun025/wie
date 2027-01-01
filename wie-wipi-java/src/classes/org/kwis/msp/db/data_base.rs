use alloc::{boxed::Box, format, vec};

use jvm::{Array, ClassInstance, ClassInstanceRef, Jvm, Result as JvmResult, runtime::JavaLangString};
use jvm_class_proto::{JavaFieldProto, JavaMethodProto};
use jvm_types::{ClassAccessFlags, FieldAccessFlags, MethodAccessFlags};
use rustjava_runtime::classes::java::lang::String;

use wie_jvm_support::{WieJavaClassProto, WieJvmContext};
use wie_midp::classes::javax::microedition::rms::RecordStore;

use super::{DataComparator, DataFilter};

// class org.kwis.msp.db.DataBase
pub struct DataBase;

/// The records of a database as a KTF handset stores it: `<name>.idx` starts `qtpdb`, then the
/// record size and the record count as big-endian words at 5 and 9; `<name>.db` holds the
/// records back to back, each the full record size. 18 archives in the local corpus ship
/// theirs; without this a title opens its own data empty — 74cb49013d64 then asks to download
/// what it already shipped (docs/report/0414). Anything else is not ours to guess: `None`.
fn packaged_records<'a>(idx: &[u8], db: &'a [u8]) -> Option<core::iter::Take<core::slice::Chunks<'a, u8>>> {
    let word = |at: usize| Some(u32::from_be_bytes(idx.get(at..at + 4)?.try_into().ok()?) as usize);
    if !idx.starts_with(b"qtpdb") {
        return None;
    }
    let (size, count) = (word(5)?, word(9)?);
    (size > 0 && db.len() >= size.checked_mul(count)?).then(|| db.chunks(size).take(count))
}

impl DataBase {
    pub fn as_proto() -> WieJavaClassProto {
        WieJavaClassProto {
            name: "org/kwis/msp/db/DataBase",
            parent_class: Some("java/lang/Object"),
            interfaces: vec![],
            methods: vec![
                JavaMethodProto::new(
                    "<init>",
                    "(Ljavax/microedition/rms/RecordStore;)V",
                    Self::init,
                    MethodAccessFlags::PRIVATE,
                ),
                JavaMethodProto::new(
                    "openDataBase",
                    "(Ljava/lang/String;IZ)Lorg/kwis/msp/db/DataBase;",
                    Self::open_data_base,
                    MethodAccessFlags::PUBLIC | MethodAccessFlags::STATIC,
                ),
                JavaMethodProto::new(
                    "openDataBase",
                    "(Ljava/lang/String;IZI)Lorg/kwis/msp/db/DataBase;",
                    Self::open_data_base_with_flags,
                    MethodAccessFlags::PUBLIC | MethodAccessFlags::STATIC,
                ),
                JavaMethodProto::new("getNumberOfRecords", "()I", Self::get_number_of_records, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("closeDataBase", "()V", Self::close_data_base, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("insertRecord", "([B)I", Self::insert_record, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("insertRecord", "([BII)I", Self::insert_record_with_offset, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("selectRecord", "(I)[B", Self::select_record, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("updateRecord", "(I[B)V", Self::update_record, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("updateRecord", "(I[BII)V", Self::update_record_with_offset, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new(
                    "deleteDataBase",
                    "(Ljava/lang/String;)V",
                    Self::delete_data_base,
                    MethodAccessFlags::PUBLIC | MethodAccessFlags::STATIC,
                ),
                JavaMethodProto::new(
                    "deleteDataBase",
                    "(Ljava/lang/String;I)V",
                    Self::delete_data_base_with_flag,
                    MethodAccessFlags::PUBLIC | MethodAccessFlags::STATIC,
                ),
                JavaMethodProto::new("deleteRecord", "(I)V", Self::delete_record, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("selectRecord", "(I[BI)V", Self::select_record_into, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new(
                    "sortRecord",
                    "(Lorg/kwis/msp/db/DataFilter;Lorg/kwis/msp/db/DataComparator;)[I",
                    Self::sort_record,
                    MethodAccessFlags::PUBLIC,
                ),
                JavaMethodProto::new(
                    "listDataBases",
                    "()[Ljava/lang/String;",
                    Self::list_data_bases,
                    MethodAccessFlags::PUBLIC | MethodAccessFlags::STATIC,
                ),
                JavaMethodProto::new(
                    "getAccessMode",
                    "(Ljava/lang/String;)I",
                    Self::get_access_mode,
                    MethodAccessFlags::PUBLIC | MethodAccessFlags::STATIC,
                ),
                JavaMethodProto::new(
                    "getDataBaseName",
                    "()Ljava/lang/String;",
                    Self::get_data_base_name,
                    MethodAccessFlags::PUBLIC,
                ),
                JavaMethodProto::new("getDataBaseSize", "()I", Self::get_data_base_size, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("getRecordSize", "()I", Self::get_record_size, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("getSizeAvailable", "()I", Self::get_size_available, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("getLastModified", "()J", Self::get_last_modified, MethodAccessFlags::PUBLIC),
            ],
            fields: vec![
                JavaFieldProto::new("recordStore", "Ljavax/microedition/rms/RecordStore;", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("recordSize", "I", FieldAccessFlags::PRIVATE),
            ],
            access_flags: ClassAccessFlags::PUBLIC,
        }
    }

    async fn init(jvm: &Jvm, _: &mut WieJvmContext, mut this: ClassInstanceRef<Self>, record_store: ClassInstanceRef<RecordStore>) -> JvmResult<()> {
        tracing::debug!("org.kwis.msp.db.DataBase::<init>({this:?}, {record_store:?})");

        let _: () = jvm.invoke_special(&this, "java/lang/Object", "<init>", "()V", ()).await?;

        jvm.put_field(
            &mut this,
            "org/kwis/msp/db/DataBase",
            "recordStore",
            "Ljavax/microedition/rms/RecordStore;",
            record_store,
        )
        .await?;
        jvm.put_field(&mut this, "org/kwis/msp/db/DataBase", "recordSize", "I", 0).await?;

        Ok(())
    }

    async fn open_data_base(
        jvm: &Jvm,
        _: &mut WieJvmContext,
        data_base_name: ClassInstanceRef<String>,
        record_size: i32,
        create: bool,
    ) -> JvmResult<ClassInstanceRef<DataBase>> {
        tracing::debug!("org.kwis.msp.db.DataBase::openDataBase({data_base_name:?}, {record_size}, {create})");

        let result = jvm
            .invoke_static(
                "org/kwis/msp/db/DataBase",
                "openDataBase",
                "(Ljava/lang/String;IZI)Lorg/kwis/msp/db/DataBase;",
                (data_base_name, record_size, create, 0),
            )
            .await?;

        Ok(result)
    }

    async fn open_data_base_with_flags(
        jvm: &Jvm,
        context: &mut WieJvmContext,
        data_base_name: ClassInstanceRef<String>,
        record_size: i32,
        create: bool,
        flags: i32,
    ) -> JvmResult<ClassInstanceRef<DataBase>> {
        tracing::debug!("org.kwis.msp.db.DataBase::openDataBase({data_base_name:?}, {record_size}, {create}, {flags})");

        // A database the archive ships filled in is installed on first open, as the handset had it.
        // Once anything is saved under the name, the saved one wins.
        let name = JavaLangString::to_rust_string(jvm, &data_base_name).await?;
        let system = context.system();
        let (idx, db) = (
            system.filesystem().virtual_file(&format!("{name}.idx")),
            system.filesystem().virtual_file(&format!("{name}.db")),
        );
        if let (Some(idx), Some(db)) = (idx, db)
            && let Some(records) = packaged_records(&idx, &db)
            && !system.platform().database_repository().exists(&name, system.pid()).await
        {
            let mut database = system.platform().database_repository().open(&name, system.pid()).await;
            for record in records {
                database.add(record).await;
            }
        }

        // `create = false` on a missing database is `DataBaseException`, the one exception this API
        // declares — not MIDP's RecordStoreNotFoundException, which a KTF title does not catch.
        let record_store: ClassInstanceRef<RecordStore> = match jvm
            .invoke_static(
                "javax/microedition/rms/RecordStore",
                "openRecordStore",
                "(Ljava/lang/String;Z)Ljavax/microedition/rms/RecordStore;",
                (data_base_name, create),
            )
            .await
        {
            Err(jvm::JavaError::JavaException(e)) if jvm.is_instance(&*e, "javax/microedition/rms/RecordStoreNotFoundException") => {
                return Err(jvm.exception("org/kwis/msp/db/DataBaseException", "database not found").await);
            }
            x => x?,
        };

        let mut instance: ClassInstanceRef<DataBase> = jvm
            .new_class("org/kwis/msp/db/DataBase", "(Ljavax/microedition/rms/RecordStore;)V", (record_store,))
            .await?
            .into();
        jvm.put_field(&mut instance, "org/kwis/msp/db/DataBase", "recordSize", "I", record_size)
            .await?;

        Ok(instance)
    }

    async fn get_number_of_records(jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<i32> {
        tracing::debug!("org.kwis.msp.db.DataBase::getNumberOfRecords({this:?})");

        let record_store: Box<dyn ClassInstance> = jvm
            .get_field(&this, "org/kwis/msp/db/DataBase", "recordStore", "Ljavax/microedition/rms/RecordStore;")
            .await?;
        jvm.invoke_virtual(&record_store, "javax/microedition/rms/RecordStore", "getNumRecords", "()I", ())
            .await
    }

    async fn close_data_base(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<DataBase>) -> JvmResult<()> {
        tracing::debug!("org.kwis.msp.db.DataBase::closeDataBase({this:?})");

        let record_store: Box<dyn ClassInstance> = jvm
            .get_field(&this, "org/kwis/msp/db/DataBase", "recordStore", "Ljavax/microedition/rms/RecordStore;")
            .await?;
        jvm.invoke_virtual(&record_store, "javax/microedition/rms/RecordStore", "closeRecordStore", "()V", ())
            .await
    }

    async fn insert_record(
        jvm: &Jvm,
        _context: &mut WieJvmContext,
        this: ClassInstanceRef<Self>,
        data: ClassInstanceRef<Array<i8>>,
    ) -> JvmResult<i32> {
        tracing::debug!("org.kwis.msp.db.DataBase::insertRecord({this:?}, {data:?})");

        let length = jvm.array_length(&data).await? as i32;
        let result = jvm
            .invoke_virtual(&this, "org/kwis/msp/db/DataBase", "insertRecord", "([BII)I", (data, 0, length))
            .await?;

        Ok(result)
    }

    async fn insert_record_with_offset(
        jvm: &Jvm,
        _context: &mut WieJvmContext,
        this: ClassInstanceRef<Self>,
        data: ClassInstanceRef<Array<i8>>,
        offset: i32,
        num_bytes: i32,
    ) -> JvmResult<i32> {
        tracing::debug!("org.kwis.msp.db.DataBase::insertRecord({this:?}, {data:?}, {offset}, {num_bytes})");

        let record_store: Box<dyn ClassInstance> = jvm
            .get_field(&this, "org/kwis/msp/db/DataBase", "recordStore", "Ljavax/microedition/rms/RecordStore;")
            .await?;
        let record_id = jvm
            .invoke_virtual(
                &record_store,
                "javax/microedition/rms/RecordStore",
                "addRecord",
                "([BII)I",
                (data, offset, num_bytes),
            )
            .await?;

        Ok(DataBase::to_wipi_record_id(record_id))
    }

    async fn select_record(jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>, record_id: i32) -> JvmResult<ClassInstanceRef<i8>> {
        tracing::debug!("org.kwis.msp.db.DataBase::selectRecord({this:?}, {record_id})");

        let record_id = DataBase::to_midp_record_id(record_id);

        let record_store: Box<dyn ClassInstance> = jvm
            .get_field(&this, "org/kwis/msp/db/DataBase", "recordStore", "Ljavax/microedition/rms/RecordStore;")
            .await?;
        let result = jvm
            .invoke_virtual(&record_store, "javax/microedition/rms/RecordStore", "getRecord", "(I)[B", (record_id,))
            .await;

        // TODO check exception type
        if result.is_err() {
            return Err(jvm.exception("org/kwis/msp/db/DataBaseRecordException", "Record not found").await);
        }

        Ok(result.unwrap())
    }

    async fn update_record(
        jvm: &Jvm,
        _context: &mut WieJvmContext,
        this: ClassInstanceRef<Self>,
        record_id: i32,
        data: ClassInstanceRef<Array<i8>>,
    ) -> JvmResult<()> {
        tracing::debug!("org.kwis.msp.db.DataBase::updateRecord({this:?}, {record_id}, {data:?})");

        let length = jvm.array_length(&data).await? as i32;

        let _: () = jvm
            .invoke_virtual(
                &this,
                "org/kwis/msp/db/DataBase",
                "updateRecord",
                "(I[BII)V",
                (record_id, data, 0, length),
            )
            .await?;

        Ok(())
    }

    async fn update_record_with_offset(
        jvm: &Jvm,
        _context: &mut WieJvmContext,
        this: ClassInstanceRef<Self>,
        record_id: i32,
        data: ClassInstanceRef<Array<i8>>,
        offset: i32,
        num_bytes: i32,
    ) -> JvmResult<()> {
        tracing::debug!("org.kwis.msp.db.DataBase::updateRecord({this:?}, {record_id}, {data:?}, {offset}, {num_bytes})");

        let record_id = DataBase::to_midp_record_id(record_id);

        let record_store: Box<dyn ClassInstance> = jvm
            .get_field(&this, "org/kwis/msp/db/DataBase", "recordStore", "Ljavax/microedition/rms/RecordStore;")
            .await?;
        let _: () = jvm
            .invoke_virtual(
                &record_store,
                "javax/microedition/rms/RecordStore",
                "setRecord",
                "(I[BII)V",
                (record_id, data, offset, num_bytes),
            )
            .await?;

        Ok(())
    }

    async fn delete_data_base(jvm: &Jvm, _: &mut WieJvmContext, data_base_name: ClassInstanceRef<String>) -> JvmResult<()> {
        tracing::debug!("org.kwis.msp.db.DataBase::deleteDataBase({data_base_name:?})");

        let _: () = jvm
            .invoke_static(
                "org/kwis/msp/db/DataBase",
                "deleteDataBase",
                "(Ljava/lang/String;I)V",
                (data_base_name, 0),
            )
            .await?;

        Ok(())
    }

    // `flag` is the access mode `openDataBase(name, size, create, flag)` takes (WIPI-C's
    // `MC_dbDeleteDataBase` has the same argument). `open_data_base_with_flags` keeps every mode in one
    // namespace, so the store a flag opened is the store the same name deletes (upstream #2040).
    // A database that is not there is `DataBaseException`, as in `open_data_base_with_flags`.
    async fn delete_data_base_with_flag(jvm: &Jvm, _: &mut WieJvmContext, data_base_name: ClassInstanceRef<String>, flag: i32) -> JvmResult<()> {
        tracing::debug!("org.kwis.msp.db.DataBase::deleteDataBase({data_base_name:?}, {flag})");

        let result: JvmResult<()> = jvm
            .invoke_static(
                "javax/microedition/rms/RecordStore",
                "deleteRecordStore",
                "(Ljava/lang/String;)V",
                (data_base_name,),
            )
            .await;
        match result {
            Err(jvm::JavaError::JavaException(e)) if jvm.is_instance(&*e, "javax/microedition/rms/RecordStoreException") => {
                Err(jvm.exception("org/kwis/msp/db/DataBaseException", "Cannot delete database").await)
            }
            result => result,
        }
    }

    async fn delete_record(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>, record_id: i32) -> JvmResult<()> {
        tracing::debug!("org.kwis.msp.db.DataBase::deleteRecord({this:?}, {record_id})");

        let record_id = DataBase::to_midp_record_id(record_id);
        let record_store: Box<dyn ClassInstance> = jvm
            .get_field(&this, "org/kwis/msp/db/DataBase", "recordStore", "Ljavax/microedition/rms/RecordStore;")
            .await?;
        let result: JvmResult<()> = jvm
            .invoke_virtual(&record_store, "javax/microedition/rms/RecordStore", "deleteRecord", "(I)V", (record_id,))
            .await;
        if result.is_err() {
            return Err(jvm.exception("org/kwis/msp/db/DataBaseRecordException", "Record not found").await);
        }

        Ok(())
    }

    async fn select_record_into(
        jvm: &Jvm,
        _: &mut WieJvmContext,
        this: ClassInstanceRef<Self>,
        record_id: i32,
        buffer: ClassInstanceRef<Array<i8>>,
        offset: i32,
    ) -> JvmResult<()> {
        tracing::debug!("org.kwis.msp.db.DataBase::selectRecord({this:?}, {record_id}, {buffer:?}, {offset})");

        let record_id = DataBase::to_midp_record_id(record_id);
        let record_store: Box<dyn ClassInstance> = jvm
            .get_field(&this, "org/kwis/msp/db/DataBase", "recordStore", "Ljavax/microedition/rms/RecordStore;")
            .await?;
        let record_size: JvmResult<i32> = jvm
            .invoke_virtual(&record_store, "javax/microedition/rms/RecordStore", "getRecordSize", "(I)I", (record_id,))
            .await;
        let record_size = match record_size {
            Ok(record_size) => record_size,
            Err(_) => return Err(jvm.exception("org/kwis/msp/db/DataBaseRecordException", "Record not found").await),
        };

        let buffer_length = jvm.array_length(&buffer).await? as i64;
        if offset < 0 || i64::from(offset) + i64::from(record_size) > buffer_length {
            return Err(jvm
                .exception("java/lang/IllegalArgumentException", "buffer is too small for the record")
                .await);
        }

        let _: i32 = jvm
            .invoke_virtual(
                &record_store,
                "javax/microedition/rms/RecordStore",
                "getRecord",
                "(I[BI)I",
                (record_id, buffer, offset),
            )
            .await?;

        Ok(())
    }

    async fn sort_record(
        _: &Jvm,
        _: &mut WieJvmContext,
        this: ClassInstanceRef<Self>,
        filter: ClassInstanceRef<DataFilter>,
        comparator: ClassInstanceRef<DataComparator>,
    ) -> JvmResult<ClassInstanceRef<Array<i32>>> {
        tracing::warn!("stub org.kwis.msp.db.DataBase::sortRecord({this:?}, {filter:?}, {comparator:?})");

        Ok(ClassInstanceRef::new(None))
    }

    async fn list_data_bases(jvm: &Jvm, _: &mut WieJvmContext) -> JvmResult<ClassInstanceRef<Array<String>>> {
        tracing::debug!("org.kwis.msp.db.DataBase::listDataBases()");

        jvm.invoke_static("javax/microedition/rms/RecordStore", "listRecordStores", "()[Ljava/lang/String;", ())
            .await
    }

    async fn get_access_mode(_: &Jvm, _: &mut WieJvmContext, data_base_name: ClassInstanceRef<String>) -> JvmResult<i32> {
        tracing::warn!("stub org.kwis.msp.db.DataBase::getAccessMode({data_base_name:?})");

        Ok(0)
    }

    async fn get_data_base_name(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<ClassInstanceRef<String>> {
        tracing::debug!("org.kwis.msp.db.DataBase::getDataBaseName({this:?})");

        let record_store: Box<dyn ClassInstance> = jvm
            .get_field(&this, "org/kwis/msp/db/DataBase", "recordStore", "Ljavax/microedition/rms/RecordStore;")
            .await?;
        jvm.get_field(&record_store, "javax/microedition/rms/RecordStore", "dbName", "Ljava/lang/String;")
            .await
    }

    async fn get_data_base_size(_: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<i32> {
        tracing::warn!("stub org.kwis.msp.db.DataBase::getDataBaseSize({this:?})");

        Ok(0)
    }

    async fn get_record_size(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<i32> {
        tracing::debug!("org.kwis.msp.db.DataBase::getRecordSize({this:?})");

        jvm.get_field(&this, "org/kwis/msp/db/DataBase", "recordSize", "I").await
    }

    async fn get_size_available(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<i32> {
        tracing::debug!("org.kwis.msp.db.DataBase::getSizeAvailable({this:?})");

        let record_store: Box<dyn ClassInstance> = jvm
            .get_field(&this, "org/kwis/msp/db/DataBase", "recordStore", "Ljavax/microedition/rms/RecordStore;")
            .await?;
        jvm.invoke_virtual(&record_store, "javax/microedition/rms/RecordStore", "getSizeAvailable", "()I", ())
            .await
    }

    async fn get_last_modified(_: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<i64> {
        tracing::warn!("stub org.kwis.msp.db.DataBase::getLastModified({this:?})");

        Ok(0)
    }

    // wipi record id starts with 0 but midp record id starts with 1
    fn to_midp_record_id(wipi_record_id: i32) -> i32 {
        wipi_record_id + 1
    }

    fn to_wipi_record_id(midp_record_id: i32) -> i32 {
        midp_record_id - 1
    }
}

#[cfg(test)]
mod test {
    use alloc::boxed::Box;

    use jvm::{Array, ClassInstanceRef, JavaError, Result as JvmResult, runtime::JavaLangString};
    use rustjava_runtime::classes::java::lang::String;
    use test_utils::{TestPlatform, run_jvm_test, run_jvm_test_with_system};
    use wie_util::Result;

    use crate::get_protos;

    use super::DataBase;

    // A title opens its shipped database without create and reads what the archive holds — the
    // handset's `.idx` header and its records — instead of the DataBaseException an empty install gives.
    #[test]
    fn a_shipped_database_opens_with_its_records() -> Result<()> {
        run_jvm_test_with_system(
            Box::new([wie_midp::get_protos().into(), get_protos().into()]),
            Box::new(TestPlatform::new()),
            |jvm, system| async move {
                let mut idx = b"qtpdb".to_vec();
                idx.extend([0, 0, 0, 3, 0, 0, 0, 2]);
                idx.resize(45, 0);
                system.filesystem().add_virtual("D/Config.idx", idx);
                system.filesystem().add_virtual("D/Config.db", b"abcdef".to_vec());

                let name: ClassInstanceRef<String> = JavaLangString::from_rust_string(&jvm, "/D/Config").await?.into();
                let database: ClassInstanceRef<DataBase> = jvm
                    .invoke_static(
                        "org/kwis/msp/db/DataBase",
                        "openDataBase",
                        "(Ljava/lang/String;IZ)Lorg/kwis/msp/db/DataBase;",
                        (name, 3, false),
                    )
                    .await?;
                let count: i32 = jvm
                    .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "getNumberOfRecords", "()I", ())
                    .await?;
                assert_eq!(count, 2);
                let second: ClassInstanceRef<Array<i8>> = jvm
                    .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "selectRecord", "(I)[B", (1,))
                    .await?;
                assert_eq!(jvm.load_array::<i8>(&second, 0, 3).await?, [b'd' as i8, b'e' as i8, b'f' as i8]);

                Ok(())
            },
        )
    }

    #[test]
    fn packaged_records_needs_the_header_and_every_record() {
        let mut idx = b"qtpdb".to_vec();
        idx.extend([0, 0, 0, 2, 0, 0, 0, 2]);
        assert_eq!(super::packaged_records(&idx, b"abcd").map(|r| r.count()), Some(2));
        assert!(super::packaged_records(&idx, b"abc").is_none());
        assert!(super::packaged_records(b"xtpdb\0\0\0\x02\0\0\0\x02", b"abcd").is_none());
    }

    #[test]
    fn test_database_state_selection_and_stubs() -> Result<()> {
        run_jvm_test(Box::new([wie_midp::get_protos().into(), get_protos().into()]), |jvm| async move {
            let name: ClassInstanceRef<String> = JavaLangString::from_rust_string(&jvm, "storage-handset").await?.into();
            let database: ClassInstanceRef<DataBase> = jvm
                .invoke_static(
                    "org/kwis/msp/db/DataBase",
                    "openDataBase",
                    "(Ljava/lang/String;IZ)Lorg/kwis/msp/db/DataBase;",
                    (name.clone(), 32, true),
                )
                .await?;

            let database_name: ClassInstanceRef<String> = jvm
                .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "getDataBaseName", "()Ljava/lang/String;", ())
                .await?;
            assert_eq!(JavaLangString::to_rust_string(&jvm, &database_name).await?.as_str(), "storage-handset");

            let record_size: i32 = jvm
                .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "getRecordSize", "()I", ())
                .await?;
            assert_eq!(record_size, 32);

            let mut record = jvm.instantiate_array("B", 3).await?;
            jvm.store_array(&mut record, 0, [1i8, 2, 3]).await?;
            let record_id: i32 = jvm
                .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "insertRecord", "([B)I", (record,))
                .await?;

            let mut buffer = jvm.instantiate_array("B", 5).await?;
            jvm.store_array(&mut buffer, 0, [9i8; 5]).await?;
            let _: () = jvm
                .invoke_virtual(
                    &database,
                    "org/kwis/msp/db/DataBase",
                    "selectRecord",
                    "(I[BI)V",
                    (record_id, buffer.clone(), 1),
                )
                .await?;
            assert_eq!(jvm.load_array::<i8>(&buffer, 0, 5).await?, [9i8, 1, 2, 3, 9]);

            let short_buffer = jvm.instantiate_array("B", 3).await?;
            let short_result: JvmResult<()> = jvm
                .invoke_virtual(
                    &database,
                    "org/kwis/msp/db/DataBase",
                    "selectRecord",
                    "(I[BI)V",
                    (record_id, short_buffer, 1),
                )
                .await;
            let Err(JavaError::JavaException(exception)) = short_result else {
                panic!("selectRecord accepted a buffer smaller than the record");
            };
            assert!(jvm.is_instance(&*exception, "java/lang/IllegalArgumentException"));

            let missing_result: JvmResult<()> = jvm
                .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "selectRecord", "(I[BI)V", (99, buffer.clone(), 0))
                .await;
            let Err(JavaError::JavaException(exception)) = missing_result else {
                panic!("selectRecord accepted an unknown record ID");
            };
            assert!(jvm.is_instance(&*exception, "org/kwis/msp/db/DataBaseRecordException"));

            let sorted: ClassInstanceRef<Array<i32>> = jvm
                .invoke_virtual(
                    &database,
                    "org/kwis/msp/db/DataBase",
                    "sortRecord",
                    "(Lorg/kwis/msp/db/DataFilter;Lorg/kwis/msp/db/DataComparator;)[I",
                    (ClassInstanceRef::<()>::new(None), ClassInstanceRef::<()>::new(None)),
                )
                .await?;
            assert!(sorted.is_null());

            let databases: ClassInstanceRef<Array<String>> = jvm
                .invoke_static("org/kwis/msp/db/DataBase", "listDataBases", "()[Ljava/lang/String;", ())
                .await?;
            assert_eq!(jvm.array_length(&databases).await?, 0);

            let access_mode: i32 = jvm
                .invoke_static("org/kwis/msp/db/DataBase", "getAccessMode", "(Ljava/lang/String;)I", (name.clone(),))
                .await?;
            let database_size: i32 = jvm
                .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "getDataBaseSize", "()I", ())
                .await?;
            let size_available: i32 = jvm
                .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "getSizeAvailable", "()I", ())
                .await?;
            let last_modified: i64 = jvm
                .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "getLastModified", "()J", ())
                .await?;
            assert_eq!(access_mode, 0);
            assert_eq!(database_size, 0);
            assert_eq!(size_available, 1_000_000);
            assert_eq!(last_modified, 0);

            let _: () = jvm
                .invoke_static("org/kwis/msp/db/DataBase", "deleteDataBase", "(Ljava/lang/String;I)V", (name, 1))
                .await?;

            Ok(())
        })
    }

    // 96dc32e781d3 opens with create = false on its first run and takes the «new game» path only on
    // DataBaseException; an empty database it was handed instead ended in an NPE at startApp.
    #[test]
    fn test_open_without_create_on_a_missing_database_is_data_base_exception() -> Result<()> {
        run_jvm_test(Box::new([wie_midp::get_protos().into(), get_protos().into()]), |jvm| async move {
            let name: ClassInstanceRef<String> = JavaLangString::from_rust_string(&jvm, "missing-db").await?.into();
            let missing: JvmResult<ClassInstanceRef<DataBase>> = jvm
                .invoke_static(
                    "org/kwis/msp/db/DataBase",
                    "openDataBase",
                    "(Ljava/lang/String;IZ)Lorg/kwis/msp/db/DataBase;",
                    (name.clone(), 32, false),
                )
                .await;
            let Err(JavaError::JavaException(exception)) = missing else {
                panic!("opening a missing database without create succeeded");
            };
            assert!(jvm.is_instance(&*exception, "org/kwis/msp/db/DataBaseException"));

            let _: ClassInstanceRef<DataBase> = jvm
                .invoke_static(
                    "org/kwis/msp/db/DataBase",
                    "openDataBase",
                    "(Ljava/lang/String;IZ)Lorg/kwis/msp/db/DataBase;",
                    (name.clone(), 32, true),
                )
                .await?;
            let _: ClassInstanceRef<DataBase> = jvm
                .invoke_static(
                    "org/kwis/msp/db/DataBase",
                    "openDataBase",
                    "(Ljava/lang/String;IZ)Lorg/kwis/msp/db/DataBase;",
                    (name, 32, false),
                )
                .await?;

            Ok(())
        })
    }

    // f5bd7a91a107 saves with deleteDataBase -> openDataBase(create) -> insertRecord and reads record 0.
    #[test]
    fn test_delete_database_removes_it_and_rejects_a_missing_one() -> Result<()> {
        run_jvm_test(Box::new([wie_midp::get_protos().into(), get_protos().into()]), |jvm| async move {
            let name: ClassInstanceRef<String> = JavaLangString::from_rust_string(&jvm, "delete-database").await?.into();
            let save = async |value: i8| -> JvmResult<ClassInstanceRef<DataBase>> {
                let database: ClassInstanceRef<DataBase> = jvm
                    .invoke_static(
                        "org/kwis/msp/db/DataBase",
                        "openDataBase",
                        "(Ljava/lang/String;IZ)Lorg/kwis/msp/db/DataBase;",
                        (name.clone(), 32, true),
                    )
                    .await?;
                let mut record = jvm.instantiate_array("B", 1).await?;
                jvm.store_array(&mut record, 0, [value]).await?;
                let _: i32 = jvm
                    .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "insertRecord", "([B)I", (record,))
                    .await?;
                Ok(database)
            };

            save(1).await?;
            let _: () = jvm
                .invoke_static("org/kwis/msp/db/DataBase", "deleteDataBase", "(Ljava/lang/String;)V", (name.clone(),))
                .await?;
            let database = save(2).await?;
            let count: i32 = jvm
                .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "getNumberOfRecords", "()I", ())
                .await?;
            assert_eq!(count, 1);
            let first: ClassInstanceRef<Array<i8>> = jvm
                .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "selectRecord", "(I)[B", (0,))
                .await?;
            assert_eq!(jvm.load_array::<i8>(&first, 0, 1).await?, [2]);

            // The two-argument form deletes the same store; a second delete finds nothing.
            let _: () = jvm
                .invoke_static("org/kwis/msp/db/DataBase", "deleteDataBase", "(Ljava/lang/String;I)V", (name.clone(), 1))
                .await?;
            for (signature, flagged) in [("(Ljava/lang/String;)V", false), ("(Ljava/lang/String;I)V", true)] {
                let missing: JvmResult<()> = if flagged {
                    jvm.invoke_static("org/kwis/msp/db/DataBase", "deleteDataBase", signature, (name.clone(), 1))
                        .await
                } else {
                    jvm.invoke_static("org/kwis/msp/db/DataBase", "deleteDataBase", signature, (name.clone(),))
                        .await
                };
                let Err(JavaError::JavaException(exception)) = missing else {
                    panic!("deleting a missing database succeeded");
                };
                assert!(jvm.is_instance(&*exception, "org/kwis/msp/db/DataBaseException"));
            }

            Ok(())
        })
    }

    #[test]
    fn test_delete_record_updates_count_and_translates_missing_ids() -> Result<()> {
        run_jvm_test(Box::new([wie_midp::get_protos().into(), get_protos().into()]), |jvm| async move {
            let name: ClassInstanceRef<String> = JavaLangString::from_rust_string(&jvm, "delete-records").await?.into();
            let database: ClassInstanceRef<DataBase> = jvm
                .invoke_static(
                    "org/kwis/msp/db/DataBase",
                    "openDataBase",
                    "(Ljava/lang/String;IZ)Lorg/kwis/msp/db/DataBase;",
                    (name, 32, true),
                )
                .await?;

            let mut first = jvm.instantiate_array("B", 2).await?;
            jvm.store_array(&mut first, 0, [1i8, 2]).await?;
            let first_id: i32 = jvm
                .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "insertRecord", "([B)I", (first,))
                .await?;

            let mut second = jvm.instantiate_array("B", 2).await?;
            jvm.store_array(&mut second, 0, [3i8, 4]).await?;
            let second_id: i32 = jvm
                .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "insertRecord", "([B)I", (second,))
                .await?;
            assert_eq!((first_id, second_id), (0, 1));

            let count: i32 = jvm
                .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "getNumberOfRecords", "()I", ())
                .await?;
            assert_eq!(count, 2);

            let _: () = jvm
                .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "deleteRecord", "(I)V", (first_id,))
                .await?;
            let count: i32 = jvm
                .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "getNumberOfRecords", "()I", ())
                .await?;
            assert_eq!(count, 1);

            let deleted: JvmResult<ClassInstanceRef<Array<i8>>> = jvm
                .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "selectRecord", "(I)[B", (first_id,))
                .await;
            let Err(JavaError::JavaException(exception)) = deleted else {
                panic!("deleted WIPI record lookup succeeded");
            };
            assert!(jvm.is_instance(&*exception, "org/kwis/msp/db/DataBaseRecordException"));

            let remaining: ClassInstanceRef<Array<i8>> = jvm
                .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "selectRecord", "(I)[B", (second_id,))
                .await?;
            assert_eq!(jvm.load_array::<i8>(&remaining, 0, 2).await?, [3i8, 4]);

            let unknown: JvmResult<()> = jvm
                .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "deleteRecord", "(I)V", (99,))
                .await;
            let Err(JavaError::JavaException(exception)) = unknown else {
                panic!("unknown WIPI record deletion succeeded");
            };
            assert!(jvm.is_instance(&*exception, "org/kwis/msp/db/DataBaseRecordException"));

            let count: i32 = jvm
                .invoke_virtual(&database, "org/kwis/msp/db/DataBase", "getNumberOfRecords", "()I", ())
                .await?;
            assert_eq!(count, 1);

            Ok(())
        })
    }
}
