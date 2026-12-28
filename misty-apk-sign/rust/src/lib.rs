//! Session-only FineID 4.0/4.1 certificate probe. No PIN, signing or write commands.
// Card identification and file paths from OpenSC 0.27.1 (card-esteid2025.c,
// pkcs15-esteid2025.c); independently implemented, not an OpenSC binding.
const ATR_2022: &[u8] = &[0x3b,0x7f,0x96,0,0,0x80,0x31,0xb8,0x65,0xb0,0x85,0x05,0,0x11,0x12,0x24,0x60,0x82,0x90,0];
const ATR_2025: &[u8] = &[0x3b,0x7f,0x96,0,0,0x80,0x31,0xb8,0x65,0xb0,0x85,0x05,0x10,0x24,0x12,0x24,0x60,0x82,0x90,0];
const APP: &[u8] = &[0xA0,0,0,0,0x63,0x50,0x4B,0x43,0x53,0x2D,0x31,0x35];
const PATHS: [&[u8]; 2] = [&[0x43,0x31], &[0x50,0x16,0x43,0x32]];
const MAX_CERT: usize = 16_384;
const CHUNK: usize = 224;

type Result<T> = std::result::Result<T, String>;

struct Response { data: Vec<u8>, sw: u16 }

/// Send a single short APDU, with bounded ISO 7816 61xx and 6Cxx recovery.
/// Used by selection and certificate reads.
fn exchange(tx: &mut impl FnMut(&[u8]) -> Result<Vec<u8>>, command: &[u8], has_le: bool) -> Result<Response> {
    let mut apdu = command.to_vec();
    let mut le = has_le;
    let mut data = Vec::new();
    for _ in 0..16 {
        let reply = tx(&apdu)?;
        if reply.len() < 2 { return Err("APDU response shorter than status word".into()); }
        let end = reply.len()-2;
        let sw1 = reply[end]; let sw2 = reply[end+1];
        if sw1 == 0x6C && le && end == 0 {
            *apdu.last_mut().ok_or("Missing Le")? = sw2;
            continue;
        }
        data.extend_from_slice(&reply[..end]);
        if data.len() > MAX_CERT { return Err("APDU response exceeded size limit".into()); }
        if sw1 == 0x61 {
            apdu = vec![0x00,0xC0,0x00,0x00,sw2]; le = true;
            continue;
        }
        return Ok(Response { data, sw: u16::from_be_bytes([sw1, sw2]) });
    }
    Err("Too many APDU continuations".into())
}

fn select(tx: &mut impl FnMut(&[u8]) -> Result<Vec<u8>>, p1: u8, p2: u8, value: &[u8], le: bool) -> Result<()> {
    let mut apdu = vec![0,0xA4,p1,p2,value.len() as u8];
    apdu.extend_from_slice(value);
    if le { apdu.push(0); }
    let reply = exchange(tx,&apdu,le)?;
    if reply.sw != 0x9000 { return Err(format!("SELECT {p1:02X}/{p2:02X}: SW={:04X}",reply.sw)); }
    Ok(())
}

fn read(tx: &mut impl FnMut(&[u8]) -> Result<Vec<u8>>, offset: usize, len: usize) -> Result<Vec<u8>> {
    if offset >= 0x8000 || !(1..=256).contains(&len) { return Err("Invalid READ BINARY range".into()); }
    let apdu = [0,0xB0,(offset>>8) as u8,offset as u8,len as u8];
    let reply = exchange(tx,&apdu,true)?;
    if !matches!(reply.sw, 0x9000 | 0x6282) { return Err(format!("READ BINARY at {offset}: SW={:04X}", reply.sw)); }
    if reply.data.is_empty() || reply.data.len()>256 { return Err(format!("Invalid READ BINARY data length at {offset}")); }
    Ok(reply.data)
}

fn der_size(bytes: &[u8]) -> Result<usize> {
    if bytes.len()<2 || bytes[0]!=0x30 { return Err("Certificate is not a DER SEQUENCE".into()); }
    let first=bytes[1];
    let (header, body) = if first<128 { (2,first as usize) } else {
        let n=(first&0x7f) as usize;
        if n==0 || n>3 || bytes.len()<2+n || bytes[2]==0 { return Err("Invalid DER length".into()); }
        let mut size=0usize;
        for b in &bytes[2..2+n] { size=(size<<8)|(*b as usize); }
        if size<128 { return Err("Non-minimal DER length".into()); }
        (2+n,size)
    };
    let total=header+body;
    if body==0 || total>MAX_CERT { return Err("Certificate length outside probe limit".into()); }
    Ok(total)
}

/// Index 0 = authentication; index 1 = signature. Strictly identify the two
/// supported card ATRs before sending any APDU. No other card type is probed.
pub fn read_certificate(atr: &[u8], index: usize, mut tx: impl FnMut(&[u8]) -> Result<Vec<u8>>) -> Result<Vec<u8>> {
    if atr != ATR_2022 && atr != ATR_2025 { return Err("Unsupported ATR; expected FineID 4.0/4.1 (2022 or 2025 profile). No APDUs sent.".into()); }
    let path=PATHS.get(index).ok_or("Unknown certificate index")?;
    // SELECT application by name; request no FCI (case 3 short).
    select(&mut tx,0x04,0x0C,APP,false)?;
    // SELECT by path from MF; request FCP, as the OpenSC card driver does.
    select(&mut tx,0x08,0x04,path,true)?;
    let mut der=read(&mut tx,0,8)?;
    let total=der_size(&der)?;
    der.truncate(total);
    while der.len()<total {
        let part=read(&mut tx,der.len(),CHUNK.min(total-der.len()))?;
        let needed=total-der.len();
        der.extend_from_slice(&part[..part.len().min(needed)]);
    }
    Ok(der)
}

/// OpenSC 0.27.1 FinEID profile. Select a temporary signature template only.
/// Re-select the application to avoid inheriting certificate file context.
fn probe_template(atr: &[u8], index: usize, mut tx: impl FnMut(&[u8]) -> Result<Vec<u8>>) -> Result<Vec<u8>> {
    if atr != ATR_2022 && atr != ATR_2025 { return Err("Unsupported ATR".into()); }
    let key = *[1,2].get(index).ok_or("Unknown key")?;
    select(&mut tx,4,12,APP,false)?;
    let reply = tx(&[0,0x22,0x41,0xb6,6,0x80,1,0x54,0x84,1,key])?;
    if reply.len()!=2 { return Err("Expected MSE status word only".into()); }
    Ok(reply)
}

#[cfg(target_os="android")]
mod android {
    use super::*;
    use jni::{JNIEnv, objects::{JByteArray,JObject,JValue}, sys::{jbyteArray,jint}};
    #[no_mangle]
    pub extern "system" fn Java_net_hopiavuori_fineidprobe_Native_probe(
        mut env: JNIEnv, _receiver: JObject, transport: JObject, atr: JByteArray, index: jint, template: jint,
    ) -> jbyteArray {
        let result: Result<Vec<u8>> = (|| {
            let atr=env.convert_byte_array(&atr).map_err(|e|e.to_string())?;
            let transport_fn = |apdu: &[u8]| -> Result<Vec<u8>> {
                let request=env.byte_array_from_slice(apdu).map_err(|e|e.to_string())?;
                let request_obj=JObject::from(request);
                let response=env.call_method(&transport,"transmit","([B)[B",&[JValue::Object(&request_obj)]).map_err(|e|e.to_string())?.l().map_err(|e|e.to_string())?;
                let response=JByteArray::from(response);
                let bytes=env.convert_byte_array(&response).map_err(|e|e.to_string())?;
                env.delete_local_ref(request_obj).map_err(|e|e.to_string())?;
                env.delete_local_ref(response).map_err(|e|e.to_string())?;
                Ok(bytes)
            };
            match template {
                0 => read_certificate(&atr,index as usize,transport_fn),
                1 => probe_template(&atr,index as usize,transport_fn),
                _ => Err("Invalid operation".into()),
            }
        })();
        match result.and_then(|bytes|env.byte_array_from_slice(&bytes).map(|a|a.into_raw()).map_err(|e|e.to_string())) {
            Ok(array)=>array,
            Err(message)=>{
                if !env.exception_check().unwrap_or(true) { let _=env.throw_new("java/lang/IllegalStateException",message); }
                std::ptr::null_mut()
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    fn ok(data:&[u8])->Vec<u8> { [data,&[0x90,0]].concat() }
    #[test] fn reads_both_card_profiles_and_paths() {
        let cert=[vec![0x30,0x82,0x01,0x2c],vec![0x55;300]].concat();
        for atr in [ATR_2022,ATR_2025] {
            for index in 0..2 {
                let mut selected=false;
                let reconstructed=read_certificate(atr,index,|a|match a[1] {
                    0xA4 if a[2]==4=>{ assert_eq!(&a[5..],APP); Ok(ok(&[])) },
                    0xA4 if a[2]==8=>{ assert_eq!(&a[5..a.len()-1],PATHS[index]); selected=true; Ok(ok(&[])) },
                    0xB0=>{ assert!(selected); let o=u16::from_be_bytes([a[2],a[3]]) as usize; let n=a[4] as usize; Ok(ok(&cert[o..(o+n).min(cert.len())])) },
                    _=>panic!("Unexpected command")
                }).unwrap();
                assert_eq!(reconstructed,cert);
            }
        }
    }
    #[test] fn unknown_card_never_receives_apdu() { assert!(read_certificate(&[0x3b],0,|_|panic!("no card commands")).is_err()); }
    #[test] fn rejects_bad_lengths() { for input in [&[0x30,0x80][..],&[0x30,0x83,0x01,0,0],&[0x31,1,1],&[0x30,0x81,1]] { assert!(der_size(input).is_err()); } }
    #[test] fn retries_le_and_get_response() {
        let mut calls=0;
        let result=exchange(&mut |a|{calls+=1; match calls {1=>Ok(vec![0x6c,0x02]),2=>{assert_eq!(a[4],2);Ok(vec![1,0x61,0x01])},3=>{assert_eq!(a,[0,0xc0,0,0,1]);Ok(ok(&[2]))},_=>panic!()}}, &[0,0xb0,0,0,8],true).unwrap();
        assert_eq!(result.data,[1,2]); assert_eq!(result.sw,0x9000);
    }
    #[test] fn rejects_short_reply() { assert!(exchange(&mut |_|Ok(vec![0]),&[0,0xb0,0,0,8],true).is_err()); }

    #[test] fn templates_are_exact_and_never_retry() {
        for atr in [ATR_2022,ATR_2025] {
            for i in 0..2 {
                for status in [[0x90,0],[0x69,0x82],[0x6c,0x10]] {
                    let mut sent=Vec::new();
                    let sw=probe_template(atr,i,|cmd|{
                        sent.push(cmd.to_vec());
                        if sent.len()==1 {Ok(ok(&[]))} else {Ok(status.to_vec())}
                    }).unwrap();
                    assert_eq!(sent,vec![[&[0,164,4,12,12][..],APP].concat(),vec![0,34,65,182,6,128,1,84,132,1,i as u8+1]]);
                    assert_eq!(sw,status);
                }
            }
        }
    }
    #[test] fn template_guards() {
        assert!(probe_template(&[],0,|_|panic!()).is_err());
        assert!(probe_template(ATR_2022,2,|_|panic!()).is_err());
        assert!(probe_template(ATR_2022,1,|a|if a[1]==164 {Ok(ok(&[]))} else {Ok(vec![0])}).is_err());
        assert!(probe_template(ATR_2022,0,|a|{assert_eq!(a[1],164);Ok(vec![105,130])}).is_err());
    }
}
