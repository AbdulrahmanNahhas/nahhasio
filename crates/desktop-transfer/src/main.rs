//! Private development-fixture transport. stdout is binary; stderr is diagnostic only.
mod fixture;

use nahhasio_desktop_transfer::TorrentPlayback;
use std::{
    io::{self, BufWriter, Read, Write},
    path::Path,
    sync::mpsc,
    thread,
};

fn main() -> Result<(), Box<dyn std::error::Error>> {
    let mut args = std::env::args_os().skip(1);
    let mode = args.next().ok_or("generated video path required")?;
    let seed = mode == "--seed";
    let video = if seed {
        args.next().ok_or("generated video path required")?
    } else {
        mode
    };
    if args.next().is_some() {
        return Err("only a generated video path is accepted".into());
    }
    if seed {
        return Ok(fixture::seed_until_stdin_closes(Path::new(&video))?);
    }
    let fixture = fixture::open(Path::new(&video))?;
    serve(&fixture.playback)?;
    Ok(())
}

// Big endian: initial u64 file size, then one (u64 offset, u32 length) request at
// a time. Each reply is a u32 length and that many verified bytes (zero on error).
// stdin EOF cancels even a read waiting on peers.
fn serve(playback: &TorrentPlayback) -> io::Result<()> {
    thread::scope(|scope| {
        let (send, receive) = mpsc::sync_channel::<(u64, u32)>(1);
        let output = scope.spawn(move || {
            let mut out = BufWriter::new(io::stdout().lock());
            out.write_all(&playback.size().to_be_bytes())?;
            out.flush()?;
            for (offset, length) in receive {
                match playback.read(offset, length as usize) {
                    Ok(bytes) => {
                        out.write_all(&(bytes.len() as u32).to_be_bytes())?;
                        out.write_all(&bytes)?;
                    }
                    Err(media_transfer::Error::Cancelled) => break,
                    Err(error) => {
                        eprintln!("torrent fixture range: {error}");
                        out.write_all(&0_u32.to_be_bytes())?;
                    }
                }
                out.flush()?;
            }
            Ok(())
        });
        let input = forward_requests(io::stdin().lock(), send);
        playback.cancel();
        let output = output
            .join()
            .map_err(|_| io::Error::other("range worker panicked"))?;
        input.and(output)
    })
}

fn forward_requests(mut input: impl Read, send: mpsc::SyncSender<(u64, u32)>) -> io::Result<()> {
    loop {
        let mut offset = [0; 8];
        let mut length = [0; 4];
        match input
            .read_exact(&mut offset)
            .and_then(|()| input.read_exact(&mut length))
        {
            Ok(()) => (),
            Err(error) if error.kind() == io::ErrorKind::UnexpectedEof => return Ok(()),
            Err(error) => return Err(error),
        }
        send.send((u64::from_be_bytes(offset), u32::from_be_bytes(length)))
            .map_err(io::Error::other)?;
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn closing_pipe_mid_request_does_not_send_a_partial_range() {
        let mut input = 123_u64.to_be_bytes().to_vec();
        input.extend(512_u32.to_be_bytes());
        input.extend([1, 2]);
        let (send, receive) = mpsc::sync_channel(2);
        forward_requests(input.as_slice(), send).unwrap();
        assert_eq!(receive.into_iter().collect::<Vec<_>>(), [(123, 512)]);
    }
}
